package com.sciencebot.pos.promotions.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.promotions.ProductPromotionDto;
import com.sciencebot.pos.promotions.ProductPromotionPriceDto;
import com.sciencebot.pos.promotions.SaveProductPromotionCommand;
import com.sciencebot.pos.promotions.PromotionCatalogDto;
import com.sciencebot.pos.promotions.PromotionDto;
import com.sciencebot.pos.promotions.PromotionFacade;
import com.sciencebot.pos.promotions.SavePromotionCommand;
import com.sciencebot.pos.promotions.VoucherDto;
import com.sciencebot.pos.promotions.internal.entities.Promotion;
import com.sciencebot.pos.promotions.internal.mappers.PromotionMapper;
import com.sciencebot.pos.promotions.internal.repositories.PromotionRepository;
import com.sciencebot.pos.settings.SettingsFacade;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class PromotionServiceImpl implements PromotionFacade {

    static final int MAX_NAME_LENGTH = 60;
    static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");
    static final int MAX_BLOCKED_DATES = 30;

    private final PromotionRepository promotionRepository;
    private final PromotionMapper mapper;
    private final SettingsFacade settingsFacade;

    private final ProductPromotionService productPromotions;

    public PromotionServiceImpl(PromotionRepository promotionRepository, PromotionMapper mapper,
                                SettingsFacade settingsFacade, ProductPromotionService productPromotions) {
        this.promotionRepository = promotionRepository;
        this.mapper = mapper;
        this.settingsFacade = settingsFacade;
        this.productPromotions = productPromotions;
    }

    @Override
    public PromotionCatalogDto list() {
        return new PromotionCatalogDto(settingsFacade.promotionsEnabled(), all());
    }

    @Override
    public PromotionCatalogDto listForPos() {
        boolean enabled = settingsFacade.promotionsEnabled();
        return new PromotionCatalogDto(enabled, enabled ? all() : List.of());
    }

    @Override
    @Transactional
    public PromotionDto create(SavePromotionCommand command) {
        Long storeId = requireStoreId();
        String name = validName(command.name());
        if (promotionRepository.existsByStoreIdAndNameIgnoreCase(storeId, name)) {
            throw duplicateName();
        }
        Promotion promotion = new Promotion();
        promotion.setStoreId(storeId);
        promotion.setName(name);
        promotion.setAmount(validAmount(command.amount()));
        applyTerms(promotion, command);
        return mapper.toDto(promotionRepository.save(promotion));
    }

    @Override
    @Transactional
    public PromotionDto update(Long id, SavePromotionCommand command) {
        Promotion promotion = requirePromotion(id);
        String name = validName(command.name());
        if (promotionRepository.existsByStoreIdAndNameIgnoreCaseAndIdNot(promotion.getStoreId(), name, id)) {
            throw duplicateName();
        }
        promotion.setName(name);
        promotion.setAmount(validAmount(command.amount()));
        applyTerms(promotion, command);
        return mapper.toDto(promotionRepository.save(promotion));
    }

    @Override
    @Transactional
    public void delete(Long id) {
        promotionRepository.delete(requirePromotion(id));
    }

    @Override
    @Transactional
    public void setEnabled(boolean enabled) {
        requireStoreId();
        settingsFacade.setPromotionsEnabled(enabled);
    }

    @Override
    public BigDecimal amountForSale(Long id) {
        if (!settingsFacade.promotionsEnabled()) {
            throw new IllegalArgumentException("Las promociones están apagadas en este local");
        }
        return requirePromotion(id).getAmount();
    }

    @Override
    public Optional<VoucherDto> voucherForSale(Long id, BigDecimal gross) {
        Promotion promotion = requirePromotion(id);
        BigDecimal minimum = promotion.getMinPurchase();
        if (minimum == null) {
            return Optional.empty();
        }
        // The server runs on the store's clock (user.timezone=America/Bogota).
        LocalDate today = LocalDate.now();
        String voucher = "El bono " + promotion.getName();
        if (promotion.getValidFrom() != null && today.isBefore(promotion.getValidFrom())) {
            throw new IllegalArgumentException(voucher + " se recibe desde el " + promotion.getValidFrom());
        }
        if (promotion.getValidUntil() != null && today.isAfter(promotion.getValidUntil())) {
            throw new IllegalArgumentException(voucher + " venció el " + promotion.getValidUntil());
        }
        if (promotion.blockedDateList().contains(today)) {
            throw new IllegalArgumentException(voucher + " no es válido hoy");
        }
        if (gross.compareTo(minimum) < 0) {
            throw new IllegalArgumentException(voucher + " aplica por compras desde $"
                    + NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CO")).format(minimum));
        }
        return Optional.of(new VoucherDto(promotion.getName(), minimum));
    }

    @Override
    public List<ProductPromotionDto> listProductPromotions() {
        return productPromotions.list();
    }

    @Override
    public List<ProductPromotionDto> listProductPromotionsForPos() {
        return productPromotions.listForPos();
    }

    @Override
    @Transactional
    public ProductPromotionDto createProductPromotion(SaveProductPromotionCommand command) {
        return productPromotions.create(command);
    }

    @Override
    @Transactional
    public ProductPromotionDto updateProductPromotion(Long id, SaveProductPromotionCommand command) {
        return productPromotions.update(id, command);
    }

    @Override
    @Transactional
    public void deleteProductPromotion(Long id) {
        productPromotions.delete(id);
    }

    @Override
    public ProductPromotionPriceDto priceForSale(Long promotionId, Long productId, Long presentationId) {
        return productPromotions.priceForSale(promotionId, productId, presentationId);
    }

    private List<PromotionDto> all() {
        return promotionRepository.findByStoreIdOrderByName(requireStoreId()).stream().map(mapper::toDto).toList();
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

    private static BigDecimal validAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.compareTo(MAX_AMOUNT) > 0
                || amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("El valor de la promoción debe ser mayor que cero, con máximo dos decimales");
        }
        return amount.setScale(2);
    }

    private static void applyTerms(Promotion promotion, SavePromotionCommand command) {
        List<LocalDate> blocked = command.blockedDates() == null ? List.of()
                : command.blockedDates().stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        BigDecimal minimum = command.minPurchase();
        if (minimum == null) {
            if (command.validFrom() != null || command.validUntil() != null || !blocked.isEmpty()) {
                throw new IllegalArgumentException("La vigencia y los días sin bono necesitan una compra mínima");
            }
        } else if (minimum.compareTo(promotion.getAmount()) <= 0 || minimum.compareTo(MAX_AMOUNT) > 0
                || minimum.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("La compra mínima debe ser mayor que el valor del bono, con máximo dos decimales");
        }
        if (command.validFrom() != null && command.validUntil() != null
                && command.validFrom().isAfter(command.validUntil())) {
            throw new IllegalArgumentException("La fecha inicial del bono no puede ser posterior a la final");
        }
        if (blocked.size() > MAX_BLOCKED_DATES) {
            throw new IllegalArgumentException("Un bono admite máximo " + MAX_BLOCKED_DATES + " días bloqueados");
        }
        promotion.setMinPurchase(minimum == null ? null : minimum.setScale(2));
        promotion.setValidFrom(command.validFrom());
        promotion.setValidUntil(command.validUntil());
        promotion.setBlockedDates(blocked.isEmpty() ? null
                : blocked.stream().map(LocalDate::toString).collect(Collectors.joining(",")));
    }

    private static IllegalArgumentException duplicateName() {
        return new IllegalArgumentException("Ya existe una promoción con ese nombre");
    }

    private Promotion requirePromotion(Long id) {
        return promotionRepository.findByIdAndStoreId(id, requireStoreId())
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
