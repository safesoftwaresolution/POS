package com.sciencebot.pos.promotions.internal.services;

import com.sciencebot.pos.audit.AuditAction;
import com.sciencebot.pos.audit.AuditFacade;
import com.sciencebot.pos.audit.FieldChange;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.promotions.ProductPromotionDto;
import com.sciencebot.pos.promotions.ProductPromotionPriceDto;
import com.sciencebot.pos.promotions.SaveProductPromotionCommand;
import com.sciencebot.pos.promotions.internal.entities.ProductPromotion;
import com.sciencebot.pos.promotions.internal.repositories.ProductPromotionRepository;
import com.sciencebot.pos.settings.SettingsFacade;
import com.sciencebot.pos.users.UserFacade;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.context.annotation.Lazy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Fixed-price promotions of a product or of one presentation, with their validity days (see
 * {@code backend/docs/modules/promotions/spec.md}, "Promociones de producto"). Every change is audited; a sale line
 * takes the price from {@link #priceForSale} and keeps a copy of what it used.
 */
@Service
@Transactional(readOnly = true)
public class ProductPromotionService {

    static final String AUDIT_ENTITY = "PRODUCT_PROMOTION";
    static final int MAX_NAME_LENGTH = 60;
    static final int MAX_DURATION_DAYS = 366;
    static final int MAX_REQUIRED_QUANTITY = 1000;
    static final BigDecimal MAX_PRICE = new BigDecimal("1000000000");

    private final ProductPromotionRepository repository;
    private final SettingsFacade settingsFacade;
    private final ProductFacade productFacade;
    private final AuditFacade auditFacade;
    private final UserFacade userFacade;

    public ProductPromotionService(ProductPromotionRepository repository, SettingsFacade settingsFacade,
                                   @Lazy ProductFacade productFacade, AuditFacade auditFacade,
                                   @Lazy UserFacade userFacade) {
        this.repository = repository;
        this.settingsFacade = settingsFacade;
        this.productFacade = productFacade;
        this.auditFacade = auditFacade;
        this.userFacade = userFacade;
    }

    /** Every promotion of the store, valid or not, the most recent first. */
    public List<ProductPromotionDto> list() {
        LocalDate today = LocalDate.now();
        return repository.findByStoreIdOrderByStartsOnDescNameAsc(requireStoreId()).stream()
                .map(p -> toDto(p, today)).toList();
    }

    /** What the POS can offer today: the promotions valid today, or none while the store switch is off. */
    public List<ProductPromotionDto> listForPos() {
        if (!settingsFacade.promotionsEnabled()) {
            return List.of();
        }
        return list().stream().filter(ProductPromotionDto::validToday).toList();
    }

    @Transactional
    public ProductPromotionDto create(SaveProductPromotionCommand command) {
        ProductPromotion promotion = new ProductPromotion();
        promotion.setStoreId(requireStoreId());
        fill(promotion, command, null);
        ProductPromotion saved = repository.save(promotion);
        audit(saved, AuditAction.CREATE, Map.of(), snapshot(saved));
        return toDto(saved, LocalDate.now());
    }

    @Transactional
    public ProductPromotionDto update(Long id, SaveProductPromotionCommand command) {
        ProductPromotion promotion = require(id);
        Map<String, Object> before = snapshot(promotion);
        fill(promotion, command, id);
        ProductPromotion saved = repository.save(promotion);
        audit(saved, AuditAction.UPDATE, before, snapshot(saved));
        return toDto(saved, LocalDate.now());
    }

    @Transactional
    public void delete(Long id) {
        ProductPromotion promotion = require(id);
        Map<String, Object> before = snapshot(promotion);
        repository.delete(promotion);
        audit(promotion, AuditAction.DELETE, before, Map.of());
    }

    /**
     * The price a sale line takes from a promotion: it has to exist in this store, be valid today and be the one linked
     * to exactly this product and presentation (null presentation = the loose unit).
     *
     * @throws IllegalArgumentException when the switch is off, it is not valid today or it is not for that item
     * @throws EntityNotFoundException when it does not exist or belongs to another store
     */
    public ProductPromotionPriceDto priceForSale(Long id, Long productId, Long presentationId) {
        if (!settingsFacade.promotionsEnabled()) {
            throw new IllegalArgumentException("Las promociones están apagadas en este local");
        }
        ProductPromotion promotion = require(id);
        if (!promotion.validOn(LocalDate.now())) {
            throw new IllegalArgumentException("La promoción " + promotion.getName() + " no está vigente (del "
                    + promotion.getStartsOn() + " al " + promotion.getEndsOn() + ")");
        }
        if (!promotion.getProductId().equals(productId) || !Objects.equals(promotion.getPresentationId(), presentationId)) {
            throw new IllegalArgumentException("La promoción " + promotion.getName()
                    + " no aplica a este producto o presentación");
        }
        BigDecimal unitPrice = promotion.getPromoPrice()
                .divide(BigDecimal.valueOf(promotion.getRequiredQuantity()), 2, RoundingMode.UNNECESSARY);
        return new ProductPromotionPriceDto(promotion.getId(), promotion.getName(), unitPrice,
                promotion.getRequiredQuantity());
    }

    private void fill(ProductPromotion promotion, SaveProductPromotionCommand command, Long ownId) {
        String name = validName(command.name());
        boolean taken = ownId == null
                ? repository.existsByStoreIdAndNameIgnoreCase(promotion.getStoreId(), name)
                : repository.existsByStoreIdAndNameIgnoreCaseAndIdNot(promotion.getStoreId(), name, ownId);
        if (taken) {
            throw new IllegalArgumentException("Ya existe una promoción con ese nombre");
        }
        if (command.productId() == null) {
            throw new IllegalArgumentException("Indica el producto de la promoción");
        }
        ProductDto product = productFacade.getById(command.productId())
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + command.productId()));
        if (!product.active()) {
            throw new IllegalArgumentException("El producto " + product.name() + " está inactivo");
        }
        if (product.soldByWeight()) {
            throw new IllegalArgumentException("Un producto por peso no admite promociones de precio fijo");
        }
        if (command.presentationId() != null) {
            PresentationDto presentation = productFacade.listPresentations(product.id()).stream()
                    .filter(p -> p.id().equals(command.presentationId())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "La presentación no existe para el producto " + product.name()));
            if (!presentation.active()) {
                throw new IllegalArgumentException("La presentación " + presentation.name() + " está inactiva");
            }
        }
        if (command.startsOn() == null) {
            throw new IllegalArgumentException("Indica desde qué día arranca la promoción");
        }
        Integer days = command.durationDays();
        if (days == null || days < 1 || days > MAX_DURATION_DAYS) {
            throw new IllegalArgumentException("La promoción dura entre 1 y " + MAX_DURATION_DAYS + " días");
        }
        int required = command.requiredQuantity() == null ? 1 : command.requiredQuantity();
        if (required < 1 || required > MAX_REQUIRED_QUANTITY) {
            throw new IllegalArgumentException("La cantidad requerida va de 1 a " + MAX_REQUIRED_QUANTITY);
        }
        BigDecimal price = validPrice(command.promoPrice());
        // The line stores a unit price: a group that does not split to the cent would not add up on the invoice.
        if (price.remainder(new BigDecimal("0.01").multiply(BigDecimal.valueOf(required))).signum() != 0) {
            throw new IllegalArgumentException("El precio del grupo debe dividirse exacto entre " + required + " unidades");
        }
        promotion.setRequiredQuantity(required);
        promotion.setName(name);
        promotion.setProductId(product.id());
        promotion.setPresentationId(command.presentationId());
        promotion.setPromoPrice(price);
        promotion.setStartsOn(command.startsOn());
        promotion.setEndsOn(command.startsOn().plusDays(days - 1L));
    }

    private ProductPromotionDto toDto(ProductPromotion p, LocalDate today) {
        String productName = productFacade.getById(p.getProductId()).map(ProductDto::name).orElse("Producto eliminado");
        String presentationName = p.getPresentationId() == null ? null
                : productFacade.listPresentations(p.getProductId()).stream()
                        .filter(x -> x.id().equals(p.getPresentationId())).map(PresentationDto::name)
                        .findFirst().orElse(null);
        return new ProductPromotionDto(p.getId(), p.getName(), p.getProductId(), productName, p.getPresentationId(),
                presentationName, p.getPromoPrice(), p.getStartsOn(), p.getEndsOn(),
                (int) ChronoUnit.DAYS.between(p.getStartsOn(), p.getEndsOn()) + 1, p.validOn(today), p.getRequiredQuantity());
    }

    /** The audited fields, to compare before and after an edit. */
    private static Map<String, Object> snapshot(ProductPromotion p) {
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("name", p.getName());
        fields.put("productId", p.getProductId());
        fields.put("presentationId", p.getPresentationId());
        fields.put("promoPrice", p.getPromoPrice() == null ? null : p.getPromoPrice().toPlainString());
        fields.put("requiredQuantity", String.valueOf(p.getRequiredQuantity()));
        fields.put("startsOn", String.valueOf(p.getStartsOn()));
        fields.put("endsOn", String.valueOf(p.getEndsOn()));
        return fields;
    }

    private void audit(ProductPromotion promotion, AuditAction action, Map<String, Object> before,
                       Map<String, Object> after) {
        Map<String, FieldChange> changes = new LinkedHashMap<>();
        for (String field : action == AuditAction.DELETE ? before.keySet() : after.keySet()) {
            Object from = before.get(field);
            Object to = after.get(field);
            if (!Objects.equals(from, to)) {
                changes.put(field, new FieldChange(from, to));
            }
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String username = auth == null ? null : auth.getName();
        Long userId = username == null ? null : userFacade.findByUsername(username).map(u -> u.id()).orElse(null);
        auditFacade.record(AUDIT_ENTITY, promotion.getId(), action, userId, username, changes);
    }

    private static String validName(String raw) {
        String name = raw == null ? "" : raw.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Indica el nombre de la promoción");
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("El nombre de la promoción admite máximo " + MAX_NAME_LENGTH + " caracteres");
        }
        return name;
    }

    private static BigDecimal validPrice(BigDecimal price) {
        if (price == null || price.signum() <= 0 || price.compareTo(MAX_PRICE) > 0
                || price.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("El precio promocional debe ser mayor que cero, con máximo dos decimales");
        }
        return price.setScale(2);
    }

    private ProductPromotion require(Long id) {
        return repository.findByIdAndStoreId(id, requireStoreId())
                .orElseThrow(() -> new EntityNotFoundException("Promoción no encontrada con ID: " + id));
    }

    private static Long requireStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
