package com.sciencebot.pos.promotions.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.promotions.ProductPromotionDto;
import com.sciencebot.pos.promotions.ProductPromotionPriceDto;
import com.sciencebot.pos.promotions.SaveProductPromotionCommand;
import com.sciencebot.pos.promotions.PromotionCatalogDto;
import com.sciencebot.pos.promotions.PromotionDto;
import com.sciencebot.pos.promotions.PromotionFacade;
import com.sciencebot.pos.promotions.SavePromotionCommand;
import com.sciencebot.pos.promotions.internal.entities.Promotion;
import com.sciencebot.pos.promotions.internal.mappers.PromotionMapper;
import com.sciencebot.pos.promotions.internal.repositories.PromotionRepository;
import com.sciencebot.pos.settings.SettingsFacade;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class PromotionServiceImpl implements PromotionFacade {

    static final int MAX_NAME_LENGTH = 60;
    static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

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
