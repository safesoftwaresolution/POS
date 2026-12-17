package com.sciencebot.pos.combos.internal.services;

import com.sciencebot.pos.combos.ComboDto;
import com.sciencebot.pos.combos.ComboFacade;
import com.sciencebot.pos.combos.SaveComboCommand;
import com.sciencebot.pos.combos.SaveComboComponentCommand;
import com.sciencebot.pos.combos.internal.entities.Combo;
import com.sciencebot.pos.combos.internal.entities.ComboItem;
import com.sciencebot.pos.combos.internal.mappers.ComboMapper;
import com.sciencebot.pos.combos.internal.repositories.ComboRepository;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Combos of the current store (see {@code backend/docs/modules/combos/spec.md}). */
@Service
@Transactional(readOnly = true)
public class ComboServiceImpl implements ComboFacade, com.sciencebot.pos.products.WeightChangeValidator {

    static final int MAX_NAME_LENGTH = 100;
    static final int MAX_COMPONENTS = 20;
    static final int MAX_COMPONENT_QUANTITY = 1000;
    private static final List<BigDecimal> TAX_RATES = List.of(BigDecimal.ZERO, new BigDecimal("5"), new BigDecimal("19"));

    private final ComboRepository comboRepository;
    private final ComboMapper mapper;
    private final ProductFacade productFacade;

    public ComboServiceImpl(ComboRepository comboRepository, ComboMapper mapper, @Lazy ProductFacade productFacade) {
        this.comboRepository = comboRepository;
        this.mapper = mapper;
        this.productFacade = productFacade;
    }

    @Override
    public List<ComboDto> list() {
        return mapper.toDtos(comboRepository.findByStoreIdOrderByName(requireStoreId()));
    }

    @Override
    public List<ComboDto> listForPos() {
        return mapper.toDtos(comboRepository.findByStoreIdAndActiveTrueOrderByName(requireStoreId())).stream()
                .filter(ComboDto::sellable)
                .toList();
    }

    @Override
    public Optional<ComboDto> getById(Long id) {
        return comboRepository.findByIdAndStoreId(id, requireStoreId()).map(mapper::toDto);
    }

    @Override
    @Transactional
    public ComboDto create(SaveComboCommand command) {
        Combo combo = new Combo();
        combo.setStoreId(requireStoreId());
        apply(combo, command);
        return mapper.toDto(comboRepository.save(combo));
    }

    @Override
    @Transactional
    public ComboDto update(Long id, SaveComboCommand command) {
        Combo combo = requireCombo(id);
        apply(combo, command);
        return mapper.toDto(comboRepository.save(combo));
    }

    @Override
    @Transactional
    public void changeStatus(Long id, boolean active) {
        Combo combo = requireCombo(id);
        combo.setActive(active);
        comboRepository.save(combo);
    }

    private void apply(Combo combo, SaveComboCommand command) {
        String name = command.name() == null ? "" : command.name().trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("El nombre del combo es obligatorio (máximo " + MAX_NAME_LENGTH + " caracteres)");
        }
        BigDecimal price = command.salePrice();
        if (price == null || price.signum() <= 0) {
            throw new IllegalArgumentException("El precio del combo debe ser mayor que cero");
        }
        List<SaveComboComponentCommand> components = command.components();
        if (components == null || components.isEmpty()) {
            throw new IllegalArgumentException("El combo debe tener al menos un producto");
        }
        if (components.size() > MAX_COMPONENTS) {
            throw new IllegalArgumentException("Un combo admite hasta " + MAX_COMPONENTS + " productos");
        }

        Set<String> seen = new HashSet<>();
        BigDecimal highestRate = BigDecimal.ZERO;
        for (SaveComboComponentCommand component : components) {
            ProductDto product = requireSellableComponent(component);
            if (!seen.add(component.productId() + "/" + component.presentationId())) {
                throw new IllegalArgumentException("El producto " + product.name()
                        + " está repetido en el combo: ajusta su cantidad en una sola línea");
            }
            BigDecimal rate = product.taxRate() == null ? BigDecimal.ZERO : product.taxRate();
            highestRate = highestRate.max(rate);
        }

        combo.setName(name);
        combo.setSalePrice(price);
        combo.setTaxRate(taxRate(command.taxRate(), highestRate));
        combo.getItems().clear();
        for (SaveComboComponentCommand component : components) {
            ComboItem item = new ComboItem();
            item.setCombo(combo);
            item.setProductId(component.productId());
            item.setPresentationId(component.presentationId());
            item.setQuantity(component.quantity());
            combo.getItems().add(item);
        }
    }

    /** The component's product, after checking it (and its presentation, if any) is active in the current store. */
    private ProductDto requireSellableComponent(SaveComboComponentCommand component) {
        if (component == null || component.productId() == null) {
            throw new IllegalArgumentException("Cada componente del combo debe indicar un producto");
        }
        if (component.quantity() < 1 || component.quantity() > MAX_COMPONENT_QUANTITY) {
            throw new IllegalArgumentException("La cantidad de cada producto del combo debe estar entre 1 y " + MAX_COMPONENT_QUANTITY);
        }
        ProductDto product = productFacade.getById(component.productId())
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + component.productId()));
        if (!product.active()) {
            throw new IllegalArgumentException("El producto " + product.name() + " está inactivo y no puede ir en un combo");
        }
        // A combo has a fixed price and a weighing does not (weighed-products.md, RN-PESO-010).
        if (product.soldByWeight()) {
            throw new IllegalArgumentException("El producto " + product.name() + " se vende por peso y no puede ir en un combo");
        }
        if (component.presentationId() != null
                && productFacade.findActivePresentation(component.productId(), component.presentationId()).isEmpty()) {
            throw new IllegalArgumentException("La presentación no existe o está inactiva para el producto " + product.name());
        }
        return product;
    }

    /** The requested rate (0, 5 or 19) or, when none is given, the highest rate among the combo's products. */
    private static BigDecimal taxRate(BigDecimal requested, BigDecimal highestOfProducts) {
        BigDecimal rate = requested == null ? highestOfProducts : requested;
        if (TAX_RATES.stream().noneMatch(allowed -> allowed.compareTo(rate) == 0)) {
            throw new IllegalArgumentException("El IVA del combo debe ser 0, 5 o 19");
        }
        return rate.setScale(2, RoundingMode.HALF_UP);
    }

    private Combo requireCombo(Long id) {
        return comboRepository.findByIdAndStoreId(id, requireStoreId())
                .orElseThrow(() -> new EntityNotFoundException("Combo no encontrado con ID: " + id));
    }

    /** A combo has a fixed price, so a product in any combo (active or not) cannot start selling by weight. */
    @Override
    public void validateBeforeSellingByWeight(Long productId, String productName) {
        if (comboRepository.existsByStoreIdAndItems_ProductId(requireStoreId(), productId)) {
            throw new IllegalArgumentException("El producto " + productName
                    + " está en un combo: quítalo del combo antes de venderlo por peso");
        }
    }

    private static Long requireStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
