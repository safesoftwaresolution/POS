package com.sciencebot.pos.products.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.SavePresentationCommand;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.entities.ProductPresentation;
import com.sciencebot.pos.products.internal.mappers.PresentationMapper;
import com.sciencebot.pos.products.internal.repositories.ProductPresentationRepository;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * Presentations of a product (pack of N, loose unit). They never carry stock: the product keeps ONE counter in base
 * units and a presentation only multiplies (see {@code backend/docs/modules/products/presentations.md}).
 */
@Service
@Transactional(readOnly = true)
public class PresentationService {

    static final int MAX_ACTIVE_PER_PRODUCT = 5;
    private static final int MAX_NAME_LENGTH = 60;
    private static final int MAX_BARCODE_LENGTH = 50;
    private static final int MAX_UNIT_CODE_LENGTH = 10;

    private final ProductPresentationRepository presentationRepository;
    private final ProductRepository productRepository;
    private final PresentationMapper mapper;

    public PresentationService(ProductPresentationRepository presentationRepository,
                               ProductRepository productRepository,
                               PresentationMapper mapper) {
        this.presentationRepository = presentationRepository;
        this.productRepository = productRepository;
        this.mapper = mapper;
    }

    public List<PresentationDto> list(Long productId) {
        Long storeId = requireStoreId();
        requireOwnProduct(productId, storeId);
        return presentationRepository.findByStoreIdAndProductIdOrderByUnitsPerPresentation(storeId, productId).stream()
                .map(mapper::toDto).toList();
    }

    /** An ACTIVE presentation of a product of the current store, or empty. */
    public Optional<PresentationDto> findActive(Long productId, Long presentationId) {
        Long storeId = requireStoreId();
        return presentationRepository.findByIdAndStoreIdAndProductId(presentationId, storeId, productId)
                .filter(ProductPresentation::isActive)
                .map(mapper::toDto);
    }

    @Transactional
    public PresentationDto create(Long productId, SavePresentationCommand command) {
        Long storeId = requireStoreId();
        Product product = requireOwnProduct(productId, storeId);
        if (product.isSoldByWeight()) {
            // Its stock counts grams: a pack would need a factor in grams (weighed-products.md, out of scope for now).
            throw new IllegalArgumentException("Un producto por peso no puede tener presentaciones");
        }
        if (presentationRepository.countByStoreIdAndProductIdAndActiveTrue(storeId, productId) >= MAX_ACTIVE_PER_PRODUCT) {
            throw new IllegalArgumentException("Un producto admite hasta " + MAX_ACTIVE_PER_PRODUCT + " presentaciones activas");
        }
        ProductPresentation presentation = new ProductPresentation();
        presentation.setStoreId(storeId);
        presentation.setProductId(productId);
        apply(presentation, command, product, null);
        return mapper.toDto(presentationRepository.save(presentation));
    }

    @Transactional
    public PresentationDto update(Long productId, Long presentationId, SavePresentationCommand command) {
        Long storeId = requireStoreId();
        Product product = requireOwnProduct(productId, storeId);
        ProductPresentation presentation = requirePresentation(presentationId, storeId, productId);
        apply(presentation, command, product, presentation.getBarcode());
        return mapper.toDto(presentationRepository.save(presentation));
    }

    @Transactional
    public void changeStatus(Long productId, Long presentationId, boolean active) {
        Long storeId = requireStoreId();
        requireOwnProduct(productId, storeId);
        ProductPresentation presentation = requirePresentation(presentationId, storeId, productId);
        if (active && !presentation.isActive()
                && presentationRepository.countByStoreIdAndProductIdAndActiveTrue(storeId, productId) >= MAX_ACTIVE_PER_PRODUCT) {
            throw new IllegalArgumentException("Un producto admite hasta " + MAX_ACTIVE_PER_PRODUCT + " presentaciones activas");
        }
        presentation.setActive(active);
        presentationRepository.save(presentation);
    }

    /** Active presentations of every product of the store, grouped by product (one query, for the POS catalog). */
    public java.util.Map<Long, List<PresentationDto>> activeByProduct() {
        return presentationRepository.findByStoreIdAndActiveTrue(requireStoreId()).stream()
                .sorted(java.util.Comparator.comparingInt(ProductPresentation::getUnitsPerPresentation))
                .collect(java.util.stream.Collectors.groupingBy(ProductPresentation::getProductId,
                        java.util.stream.Collectors.mapping(mapper::toDto, java.util.stream.Collectors.toList())));
    }

    /** Whether the product has any presentation, active or not. */
    public boolean anyFor(Long storeId, Long productId) {
        return presentationRepository.existsByStoreIdAndProductId(storeId, productId);
    }

    /** Whether a barcode is already used by a presentation of the store (products check their own). */
    public boolean barcodeInUse(Long storeId, String barcode) {
        return presentationRepository.existsByStoreIdAndBarcode(storeId, barcode);
    }

    /** Barcodes of the store's presentations that start with the prefix. */
    public List<String> barcodesWithPrefix(Long storeId, String prefix) {
        return presentationRepository.findBarcodesWithPrefix(storeId, prefix);
    }

    private void apply(ProductPresentation presentation, SavePresentationCommand command, Product product, String currentBarcode) {
        String name = command.name() == null ? "" : command.name().trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("El nombre de la presentación es obligatorio (máximo " + MAX_NAME_LENGTH + " caracteres)");
        }
        if (command.unitsPerPresentation() < 2) {
            throw new IllegalArgumentException("Una presentación adicional agrupa al menos 2 unidades");
        }
        BigDecimal price = command.salePrice();
        if (price == null || price.signum() < 0) {
            throw new IllegalArgumentException("El precio de venta no puede ser negativo");
        }
        BigDecimal unitsCost = product.getPurchasePrice().multiply(BigDecimal.valueOf(command.unitsPerPresentation()));
        if (price.compareTo(unitsCost) < 0) {
            throw new IllegalArgumentException("El precio de la presentación (" + price + ") no puede ser menor que el costo de sus "
                    + command.unitsPerPresentation() + " unidades (" + unitsCost + ")");
        }
        String barcode = blankToNull(command.barcode());
        if (barcode != null) {
            if (barcode.length() > MAX_BARCODE_LENGTH) {
                throw new IllegalArgumentException("El código de barras admite hasta " + MAX_BARCODE_LENGTH + " caracteres");
            }
            if (!barcode.equals(currentBarcode)
                    && (presentationRepository.existsByStoreIdAndBarcode(product.getStoreId(), barcode)
                    || productRepository.existsByStoreIdAndBarcode(product.getStoreId(), barcode))) {
                throw new IllegalArgumentException("Ya existe un producto o presentación con el código de barras: " + barcode);
            }
        }
        String unitCode = blankToNull(command.unitMeasureCode());
        if (unitCode != null && unitCode.length() > MAX_UNIT_CODE_LENGTH) {
            throw new IllegalArgumentException("El código de unidad de medida admite hasta " + MAX_UNIT_CODE_LENGTH + " caracteres");
        }
        presentation.setName(name);
        presentation.setUnitsPerPresentation(command.unitsPerPresentation());
        presentation.setSalePrice(price);
        presentation.setBarcode(barcode);
        presentation.setUnitMeasureCode(unitCode);
    }

    private ProductPresentation requirePresentation(Long presentationId, Long storeId, Long productId) {
        return presentationRepository.findByIdAndStoreIdAndProductId(presentationId, storeId, productId)
                .orElseThrow(() -> new EntityNotFoundException("Presentación no encontrada con ID: " + presentationId));
    }

    private Product requireOwnProduct(Long productId, Long storeId) {
        return productRepository.findById(productId)
                .filter(p -> p.getStoreId().equals(storeId))
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + productId));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static Long requireStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
