package com.sciencebot.pos.products.internal.services;

import com.sciencebot.pos.categories.CategoryDeleteValidator;
import com.sciencebot.pos.categories.CategoryFacade;
import com.sciencebot.pos.categories.CategoryProductCountProvider;
import com.sciencebot.pos.categories.SubcategoryDeleteValidator;
import com.sciencebot.pos.categories.SubcategoryFacade;
import com.sciencebot.pos.categories.SubcategoryProductCountProvider;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.products.*;
import com.sciencebot.pos.products.internal.entities.Product;
import com.sciencebot.pos.products.internal.entities.ProductLot;
import com.sciencebot.pos.products.internal.repositories.ProductLotRepository;
import com.sciencebot.pos.products.internal.repositories.ProductRepository;
import com.sciencebot.pos.products.internal.repositories.ProductSpecifications;
import com.sciencebot.pos.products.internal.mappers.ProductMapper;
import com.sciencebot.pos.storage.StorageFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.data.domain.Page;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ProductServiceImpl implements ProductFacade, CategoryDeleteValidator, CategoryProductCountProvider,
        SubcategoryDeleteValidator, SubcategoryProductCountProvider {

    private static final Logger log = LoggerFactory.getLogger(ProductServiceImpl.class);

    private static final int LOOKUP_BATCH_SIZE = 500;
    /** Tope de una fecha de vencimiento: más allá es casi seguro un error de digitación (p. ej. 2206). */
    private static final int MAX_EXPIRATION_YEARS_AHEAD = 20;
    private static final int MAX_LOT_CODE_LENGTH = 50;

    private final ProductRepository productRepository;
    private final ProductLotRepository productLotRepository;
    private final CategoryFacade categoryFacade;
    private final SubcategoryFacade subcategoryFacade;
    private final ProductMapper productMapper;
    private final StorageFacade storageFacade;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final PresentationService presentations;
    private final ProductPinService pins;
    private final InventoryFacade inventoryFacade;

    /** Other modules that may refuse selling a product by weight (combos). Setter-injected and lazy: combos need products. */
    private List<com.sciencebot.pos.products.WeightChangeValidator> weightChangeValidators = List.of();

    @org.springframework.beans.factory.annotation.Autowired
    void setWeightChangeValidators(
            @org.springframework.context.annotation.Lazy List<com.sciencebot.pos.products.WeightChangeValidator> validators) {
        this.weightChangeValidators = validators;
    }

    public ProductServiceImpl(
            ProductRepository productRepository,
            ProductLotRepository productLotRepository,
            @org.springframework.context.annotation.Lazy CategoryFacade categoryFacade,
            @org.springframework.context.annotation.Lazy SubcategoryFacade subcategoryFacade,
            ProductMapper productMapper,
            StorageFacade storageFacade,
            org.springframework.context.ApplicationEventPublisher events,
            PresentationService presentations,
            ProductPinService pins,
            @org.springframework.context.annotation.Lazy InventoryFacade inventoryFacade) {
        this.inventoryFacade = inventoryFacade;
        this.productRepository = productRepository;
        this.productLotRepository = productLotRepository;
        this.storageFacade = storageFacade;
        this.categoryFacade = categoryFacade;
        this.subcategoryFacade = subcategoryFacade;
        this.productMapper = productMapper;
        this.events = events;
        this.presentations = presentations;
        this.pins = pins;
    }

    @Override
    public Optional<ProductDto> getById(Long id) {
        Product product = requireOwnProduct(id);
        return Optional.of(toDto(product));
    }


    @Override
    @Transactional
    public int generateMissingBarcodes() {
        Long storeId = requireCurrentStoreId();
        List<Product> missing = productRepository.findByStoreIdAndBarcodeIsNullOrderById(storeId);
        if (missing.isEmpty()) {
            return 0;
        }
        java.util.Set<String> taken = new java.util.HashSet<>(productRepository.findBarcodesWithPrefix(storeId, BarcodeGenerator.PREFIX));
        taken.addAll(presentations.barcodesWithPrefix(storeId, BarcodeGenerator.PREFIX));
        long sequence = taken.stream().mapToLong(BarcodeGenerator::sequenceOf).max().orElse(0);
        for (Product product : missing) {
            String code;
            do {
                code = BarcodeGenerator.build(++sequence);
            } while (taken.contains(code));
            taken.add(code);
            product.setBarcode(code);
        }
        productRepository.saveAll(missing);
        return missing.size();
    }

    @Override
    @Transactional
    public ProductDto createProduct(CreateProductCommand command) {
        validateCommand(command.internalCode(), command.purchasePrice(), command.salePrice(), command.categoryId());
        Long storeId = requireCurrentStoreId();

        if (productRepository.existsByStoreIdAndInternalCode(storeId, command.internalCode().trim())) {
            throw new IllegalArgumentException("Ya existe un producto con el código interno: " + command.internalCode().trim());
        }

        if (command.barcode() != null && !command.barcode().isBlank()) {
            String cleanBarcode = command.barcode().trim();
            if (productRepository.existsByStoreIdAndBarcode(storeId, cleanBarcode) || presentations.barcodeInUse(storeId, cleanBarcode)) {
                throw new IllegalArgumentException("Ya existe un producto con el código de barras: " + cleanBarcode);
            }
        }

        if (command.weighed() && command.presentations() != null && !command.presentations().isEmpty()) {
            throw new IllegalArgumentException("Un producto por peso no puede tener presentaciones");
        }
        String scalePlu = scalePluFor(command.weighed(), command.scalePlu());
        if (scalePlu != null && productRepository.existsByStoreIdAndScalePlu(storeId, scalePlu)) {
            throw new IllegalArgumentException("Ya existe un producto con el código de balanza: " + scalePlu);
        }

        categoryFacade.getById(command.categoryId())
                .orElseThrow(() -> new IllegalArgumentException("La categoría especificada no existe"));

        if (command.quantityAvailable() < 0) {
            throw new IllegalArgumentException("El stock inicial no puede ser negativo");
        }

        validateSubcategory(command.subcategoryId(), command.categoryId());
        if (command.expirationDate() != null) {
            if (command.quantityAvailable() <= 0) {
                throw new IllegalArgumentException("El vencimiento del stock inicial requiere un stock inicial mayor que cero");
            }
            validateExpirationDate(command.expirationDate());
        }

        Product product = new Product();
        product.setStoreId(storeId);
        product.setInternalCode(command.internalCode().trim());
        product.setBarcode(normalizeBarcode(command.barcode()));
        product.setName(command.name().trim());
        product.setCategoryId(command.categoryId());
        product.setSubcategoryId(command.subcategoryId());
        product.setPurchasePrice(command.purchasePrice());
        product.setSalePrice(command.salePrice());
        product.setMinStock(command.minStock());
        product.setDescription(command.description() != null ? command.description().trim() : null);
        product.setImageUrl(command.imageUrl() != null ? command.imageUrl().trim() : null);
        product.setTaxRate(command.taxRate() != null ? command.taxRate() : BigDecimal.ZERO);
        product.setUnspscCode(command.unspscCode() != null ? command.unspscCode().trim() : null);
        product.setQuantityAvailable(command.quantityAvailable());
        // Sold by weight: the initial and minimum stock above are grams and both prices are per kilo.
        product.setSoldByWeight(command.weighed());
        product.setScalePlu(scalePlu);
        product.setActive(true);

        Product saved = productRepository.save(product);
        if (command.expirationDate() != null) {
            // El stock inicial entra con su vencimiento: un solo lote con todas las unidades.
            saveLot(saved, command.quantityAvailable(), command.expirationDate(), null);
        }
        // Same rules as adding them later, and in this same transaction: one invalid presentation undoes the product.
        if (command.presentations() != null) {
            command.presentations().forEach(presentation -> presentations.create(saved.getId(), presentation));
        }
        return toDto(saved);
    }

    @Override
    @Transactional
    public ProductDto updateProduct(Long id, UpdateProductCommand command) {
        Product product = requireOwnProduct(id);

        validatePrices(command.purchasePrice(), command.salePrice());

        categoryFacade.getById(command.categoryId())
                .orElseThrow(() -> new IllegalArgumentException("La categoría especificada no existe"));

        validateSubcategory(command.subcategoryId(), command.categoryId());

        if (command.barcode() != null && !command.barcode().isBlank()) {
            String cleanBarcode = command.barcode().trim();
            if (!cleanBarcode.equals(product.getBarcode())
                    && (productRepository.existsByStoreIdAndBarcode(product.getStoreId(), cleanBarcode)
                    || presentations.barcodeInUse(product.getStoreId(), cleanBarcode))) {
                throw new IllegalArgumentException("Ya existe un producto con el código de barras: " + cleanBarcode);
            }
        }

        applyWeight(product, command);

        String previousImageUrl = product.getImageUrl();
        product.setName(command.name().trim());
        product.setCategoryId(command.categoryId());
        product.setSubcategoryId(command.subcategoryId());
        product.setPurchasePrice(command.purchasePrice());
        product.setSalePrice(command.salePrice());
        product.setMinStock(command.minStock());
        product.setBarcode(normalizeBarcode(command.barcode()));
        product.setDescription(command.description() != null ? command.description().trim() : null);
        product.setImageUrl(command.imageUrl() != null ? command.imageUrl().trim() : null);
        if (command.taxRate() != null) {
            product.setTaxRate(command.taxRate());
        }
        if (command.unspscCode() != null) {
            product.setUnspscCode(command.unspscCode().trim());
        }

        Product saved = productRepository.save(product);
        releaseReplacedImage(saved, previousImageUrl);
        return toDto(saved);
    }

    private static final java.util.regex.Pattern PRODUCT_IMAGE_KEY = java.util.regex.Pattern.compile(
            "(?:imagenes-productos/tienda-(\\d+)|tienda-(\\d+)/imagenes-productos)/([A-Za-z0-9._-]+)");

    @Override
    public Optional<String> importedImageUrl(String sourceUrl) {
        return imageKeys(sourceUrl).map(keys -> storageFacade.publicUrlOf(keys[1]));
    }

    @Override
    public boolean importImage(String sourceUrl) {
        return imageKeys(sourceUrl).map(keys -> storageFacade.copyFile(keys[0], keys[1])).orElse(false);
    }

    /**
     * {origen, destino}. Una foto del propio local se queda donde está; la de otro local se copia a la carpeta del
     * actual con el mismo nombre (así repetir la importación no duplica nada y borrar la original no la afecta).
     */
    private Optional<String[]> imageKeys(String sourceUrl) {
        Long storeId = requireCurrentStoreId();
        return storageFacade.publicKeyOf(sourceUrl).map(key -> {
            java.util.regex.Matcher match = PRODUCT_IMAGE_KEY.matcher(key);
            if (!match.matches()) {
                return null;
            }
            String owner = match.group(1) != null ? match.group(1) : match.group(2);
            String target = owner.equals(String.valueOf(storeId))
                    ? key : "imagenes-productos/tienda-" + storeId + "/" + match.group(3);
            return new String[] {key, target};
        });
    }

    /**
     * Si la foto cambió o se quitó, borra la anterior de R2 para no acumular archivos huérfanos.
     * Se omite si otro producto de la tienda sigue usando esa misma URL. El borrado ocurre tras el
     * commit y un fallo de R2 solo se registra: nunca debe revertir ni romper el guardado del producto.
     * (No se borra al desactivar un producto: es reversible y debe conservar su foto.)
     */
    private void releaseReplacedImage(Product product, String previousUrl) {
        if (previousUrl == null || previousUrl.isBlank() || Objects.equals(previousUrl, product.getImageUrl())) {
            return;
        }
        Long storeId = product.getStoreId();
        if (productRepository.existsByStoreIdAndImageUrl(storeId, previousUrl)) {
            return;
        }
        Runnable delete = () -> {
            try {
                // Estructura actual y la anterior (tienda-N/imagenes-productos/), por las fotos ya subidas.
                storageFacade.deleteFileByUrl(previousUrl,
                        "imagenes-productos/tienda-" + storeId + "/", "tienda-" + storeId + "/imagenes-productos/");
            } catch (Exception e) {
                log.warn("No se pudo borrar la foto anterior del producto {} de R2: {}", product.getId(), e.getMessage());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    delete.run();
                }
            });
        } else {
            delete.run();
        }
    }

    @Override
    @Transactional
    public void changeStatus(Long id, boolean active) {
        Product product = productRepository.findById(id)
                .filter(this::belongsToCurrentStore)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + id));
        product.setActive(active);
        productRepository.save(product);
    }

    @Override
    @Transactional
    public void deleteProduct(Long id) {
        Product product = productRepository.findById(id)
                .filter(this::belongsToCurrentStore)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + id));

        product.setActive(false);
        productRepository.save(product);
    }

    @Override
    public Page<ProductDto> searchProducts(String search, Long categoryId, Boolean active, Pageable pageable) {
        Specification<Product> spec = Specification.unrestricted();
        if (search != null) {
            spec = spec.and(ProductSpecifications.hasName(search));
            spec = spec.or(ProductSpecifications.hasInternalCode(search));
            spec = spec.or(ProductSpecifications.hasBarcode(search));
        }
        if (categoryId != null) {
            spec = spec.and(ProductSpecifications.hasCategoryId(categoryId));
        }
        if (active != null) {
            spec = spec.and(ProductSpecifications.hasActive(active));
        }
        spec = spec.and(ProductSpecifications.hasStoreId(requireCurrentStoreId()));

        Page<Product> page = productRepository.findAll(spec, pageable);
        Map<Long, LocalDate> nextExpirations = nextExpirations(page.getContent());
        return page.map(product -> productMapper.toDto(product, nextExpirations.get(product.getId())));
    }

    @Override
    public List<PosProductDto> listForPos() {
        Map<Long, String> categoryNames = categoryFacade.namesById();
        Map<Long, List<PresentationDto>> presentationsByProduct = presentations.activeByProduct();
        Set<Long> pinned = pins.pinnedProductIds();
        return productRepository.findByStoreIdAndActiveTrueOrderByName(requireCurrentStoreId()).stream()
                .map(product -> productMapper.toPosDto(product, categoryNames,
                        presentationsByProduct.getOrDefault(product.getId(), List.of()),
                        pinned.contains(product.getId())))
                .toList();
    }

    @Override
    public List<PresentationDto> listPresentations(Long productId) {
        return presentations.list(productId);
    }

    @Override
    public Optional<PresentationDto> findActivePresentation(Long productId, Long presentationId) {
        return presentations.findActive(productId, presentationId);
    }

    @Override
    @Transactional
    public PresentationDto createPresentation(Long productId, SavePresentationCommand command) {
        return presentations.create(productId, command);
    }

    @Override
    @Transactional
    public PresentationDto updatePresentation(Long productId, Long presentationId, SavePresentationCommand command) {
        return presentations.update(productId, presentationId, command);
    }

    @Override
    @Transactional
    public void changePresentationStatus(Long productId, Long presentationId, boolean active) {
        presentations.changeStatus(productId, presentationId, active);
    }

    @Override
    public List<ProductDto> findByInternalCodes(Collection<String> internalCodes) {
        return findInBatches(internalCodes, productRepository::findByStoreIdAndInternalCodeIn);
    }

    @Override
    public List<ProductDto> findByBarcodes(Collection<String> barcodes) {
        return findInBatches(barcodes, productRepository::findByStoreIdAndBarcodeIn);
    }

    /** Parte la lista en lotes para no armar un IN gigante (la importación masiva puede traer miles de códigos). */
    private List<ProductDto> findInBatches(Collection<String> values,
                                           BiFunction<Long, Collection<String>, List<Product>> query) {
        Long storeId = requireCurrentStoreId();
        List<String> distinct = values.stream().filter(v -> v != null && !v.isBlank()).distinct().toList();
        List<ProductDto> result = new ArrayList<>();
        for (int from = 0; from < distinct.size(); from += LOOKUP_BATCH_SIZE) {
            List<String> batch = distinct.subList(from, Math.min(from + LOOKUP_BATCH_SIZE, distinct.size()));
            List<Product> products = query.apply(storeId, batch);
            Map<Long, LocalDate> nextExpirations = nextExpirations(products);
            products.forEach(product -> result.add(productMapper.toDto(product, nextExpirations.get(product.getId()))));
        }
        return result;
    }

    private ProductDto toDto(Product product) {
        return productMapper.toDto(product, nextExpiration(product));
    }

    /** Vencimiento del lote más próximo que aún tiene unidades (una consulta de lotes), o null si el producto no vence. */
    private LocalDate nextExpiration(Product product) {
        List<ProductLot> lots = productLotRepository
                .findByStoreIdAndProductIdOrderByExpirationDateAscIdAsc(product.getStoreId(), product.getId());
        return lots.isEmpty() ? null : ProductLotAllocator.allocate(lots, product.getQuantityAvailable()).nextExpiration(lots);
    }

    /** Lo mismo para varios productos con una sola consulta de lotes (listados). Los que no vencen no aparecen en el mapa. */
    private Map<Long, LocalDate> nextExpirations(Collection<Product> products) {
        if (products.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<ProductLot>> lotsByProduct = productLotRepository
                .findByStoreIdAndProductIdInOrderByExpirationDateAscIdAsc(requireCurrentStoreId(),
                        products.stream().map(Product::getId).toList()).stream()
                .collect(Collectors.groupingBy(ProductLot::getProductId));
        Map<Long, LocalDate> result = new HashMap<>();
        for (Product product : products) {
            List<ProductLot> lots = lotsByProduct.get(product.getId());
            if (lots != null) {
                LocalDate next = ProductLotAllocator.allocate(lots, product.getQuantityAvailable()).nextExpiration(lots);
                if (next != null) {
                    result.put(product.getId(), next);
                }
            }
        }
        return result;
    }

    // ---- Lotes de vencimiento ----

    @Override
    @Transactional
    public void addLot(Long productId, int quantity, LocalDate expirationDate, String lotCode) {
        saveLot(requireOwnProduct(productId), quantity, expirationDate, lotCode);
    }

    @Override
    public ProductLotsDto listLots(Long productId) {
        Product product = requireOwnProduct(productId);
        List<ProductLot> lots = productLotRepository
                .findByStoreIdAndProductIdOrderByExpirationDateAscIdAsc(product.getStoreId(), productId);
        ProductLotAllocator.Result allocation = ProductLotAllocator.allocate(lots, currentStock(productId));
        List<ProductLotDto> withUnits = lots.stream()
                .filter(lot -> allocation.remainingByLotId().get(lot.getId()) > 0)
                .map(lot -> new ProductLotDto(lot.getId(), lot.getLotCode(), lot.getQuantity(),
                        allocation.remainingByLotId().get(lot.getId()), lot.getExpirationDate(), lot.getReceivedAt()))
                .toList();
        return new ProductLotsDto(withUnits, allocation.undated());
    }

    @Override
    @Transactional
    public void assignLot(Long productId, int quantity, LocalDate expirationDate, String lotCode) {
        Product product = requireOwnProduct(productId);
        int undated = ProductLotAllocator.allocate(consolidate(product), currentStock(productId)).undated();
        if (quantity > undated) {
            throw new IllegalArgumentException(undated == 0
                    ? "Este producto no tiene unidades sin fecha de vencimiento"
                    : "Solo hay " + undated + " unidades sin fecha de vencimiento en este producto");
        }
        saveLot(product, quantity, expirationDate, lotCode);
    }

    @Override
    @Transactional
    public void updateLot(Long productId, Long lotId, LocalDate expirationDate, String lotCode, Integer quantity) {
        Product product = requireOwnProduct(productId);
        if (expirationDate == null) {
            throw new IllegalArgumentException("La fecha de vencimiento del lote es obligatoria");
        }
        validateExpirationDate(expirationDate);
        String normalizedCode = normalizeLotCode(lotCode);
        if (quantity != null && quantity <= 0) {
            throw new IllegalArgumentException("Las unidades del lote deben ser mayores que cero (para quitar el lote, elimínalo)");
        }

        // Primero se fija lo ya vendido: las unidades del lote pasan a ser las que realmente le quedan.
        List<ProductLot> lots = consolidate(product);
        ProductLot lot = lots.stream().filter(l -> l.getId().equals(lotId)).findFirst()
                .orElseThrow(() -> new EntityNotFoundException("Lote no encontrado con ID: " + lotId));

        if (quantity != null && quantity != lot.getQuantity()) {
            int increase = quantity - lot.getQuantity();
            if (increase > 0) {
                // Subir las unidades de un lote las toma del stock que no tiene fecha: el stock no cambia.
                int undated = ProductLotAllocator.allocate(lots, currentStock(productId)).undated();
                if (increase > undated) {
                    throw new IllegalArgumentException(undated == 0
                            ? "No hay unidades sin fecha para ampliar este lote. Sube primero el stock con una entrada o un conteo."
                            : "Solo hay " + undated + " unidades sin fecha para ampliar este lote. Sube primero el stock con una entrada o un conteo.");
                }
            }
            lot.setQuantity(quantity);
        }
        lot.setExpirationDate(expirationDate);
        lot.setLotCode(normalizedCode);
        productLotRepository.save(lot);
    }

    @Override
    @Transactional
    public void deleteLot(Long productId, Long lotId) {
        Product product = requireOwnProduct(productId);
        // Se consolida antes: así quitar este lote no revive unidades de otros lotes que ya se vendieron.
        ProductLot lot = consolidate(product).stream().filter(l -> l.getId().equals(lotId)).findFirst()
                .orElseThrow(() -> new EntityNotFoundException("Lote no encontrado con ID: " + lotId));
        productLotRepository.delete(lot);
    }

    @Override
    @Transactional
    public void consolidateLots(Long productId) {
        consolidate(requireOwnProduct(productId));
    }

    /**
     * Fija en los lotes lo ya vendido: borra los lotes agotados y deja en los parciales solo lo que les queda. El reparto
     * FEFO se deriva de "total de lotes − stock"; sin esto, un lote vendido hace tiempo seguiría sumando al total y
     * reaparecería en cuanto el stock subiera sin lote o se quitara otro lote. Devuelve los lotes que quedan.
     */
    private List<ProductLot> consolidate(Product product) {
        List<ProductLot> lots = productLotRepository
                .findByStoreIdAndProductIdOrderByExpirationDateAscIdAsc(product.getStoreId(), product.getId());
        if (lots.isEmpty()) {
            return lots;
        }
        ProductLotAllocator.Result allocation = ProductLotAllocator.allocate(lots, currentStock(product.getId()));
        List<ProductLot> kept = new ArrayList<>();
        for (ProductLot lot : lots) {
            int remaining = allocation.remainingByLotId().get(lot.getId());
            if (remaining == 0) {
                productLotRepository.delete(lot);
            } else {
                if (remaining != lot.getQuantity()) {
                    lot.setQuantity(remaining);
                    productLotRepository.save(lot);
                }
                kept.add(lot);
            }
        }
        return kept;
    }

    private ProductLot saveLot(Product product, int quantity, LocalDate expirationDate, String lotCode) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("La cantidad del lote debe ser mayor que cero");
        }
        if (expirationDate == null) {
            throw new IllegalArgumentException("La fecha de vencimiento del lote es obligatoria");
        }
        validateExpirationDate(expirationDate);

        ProductLot lot = new ProductLot();
        lot.setStoreId(product.getStoreId());
        lot.setProductId(product.getId());
        lot.setQuantity(quantity);
        lot.setExpirationDate(expirationDate);
        lot.setLotCode(normalizeLotCode(lotCode));
        return productLotRepository.save(lot);
    }

    /** Stock leído de la BD (no de la entidad, que dentro de una transacción con ventas puede estar desfasada). */
    private int currentStock(Long productId) {
        Integer stock = productRepository.findStockById(productId);
        return stock == null ? 0 : stock;
    }

    private static String normalizeLotCode(String lotCode) {
        if (lotCode == null || lotCode.isBlank()) {
            return null;
        }
        String trimmed = lotCode.trim();
        if (trimmed.length() > MAX_LOT_CODE_LENGTH) {
            throw new IllegalArgumentException("El código de lote no puede superar los " + MAX_LOT_CODE_LENGTH + " caracteres");
        }
        return trimmed;
    }

    private Product requireOwnProduct(Long id) {
        return productRepository.findById(id)
                .filter(this::belongsToCurrentStore)
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + id));
    }

    /** Un código de barras en blanco se guarda como NULL: "" chocaría con UK_products_store_barcode. */
    private static String normalizeBarcode(String barcode) {
        return barcode == null || barcode.isBlank() ? null : barcode.trim();
    }

    /** Un producto de otro local se trata como inexistente (evita filtrar su existencia). */
    private boolean belongsToCurrentStore(Product product) {
        return product.getStoreId().equals(TenantContext.getStoreId());
    }

    private static Long requireCurrentStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }

    @Override
    public void validateBeforeDelete(Long categoryId) {
        if (productRepository.existsByCategoryIdAndActiveTrue(categoryId)) {
            throw new IllegalStateException("No se puede eliminar la categoría porque tiene productos asociados activos");
        }
    }

    @Override
    public int getProductCount(Long categoryId) {
        return productRepository.countByCategoryIdAndActiveTrue(categoryId);
    }

    @Override
    public void validateSubcategoryBeforeDelete(Long subcategoryId) {
        if (productRepository.existsBySubcategoryIdAndActiveTrue(subcategoryId)) {
            throw new IllegalStateException("No se puede eliminar la subcategoría porque tiene productos asociados activos");
        }
    }

    @Override
    public int getSubcategoryProductCount(Long subcategoryId) {
        return productRepository.countBySubcategoryIdAndActiveTrue(subcategoryId);
    }

    private void validateSubcategory(Long subcategoryId, Long categoryId) {
        if (subcategoryId == null) {
            return;
        }
        var subcategory = subcategoryFacade.getById(subcategoryId)
                .orElseThrow(() -> new IllegalArgumentException("La subcategoría especificada no existe"));
        if (!subcategory.categoryId().equals(categoryId)) {
            throw new IllegalArgumentException("La subcategoría seleccionada no pertenece a la categoría elegida");
        }
    }


    /** La fecha es opcional y una ya pasada se acepta (mercancía vencida que hay que poder registrar). */
    private static void validateExpirationDate(LocalDate expirationDate) {
        if (expirationDate != null && expirationDate.isAfter(LocalDate.now().plusYears(MAX_EXPIRATION_YEARS_AHEAD))) {
            throw new IllegalArgumentException("La fecha de vencimiento no puede superar los "
                    + MAX_EXPIRATION_YEARS_AHEAD + " años a partir de hoy");
        }
    }

    private void validateCommand(String internalCode, BigDecimal purchasePrice, BigDecimal salePrice, Long categoryId) {
        if (internalCode == null || internalCode.isBlank()) {
            throw new IllegalArgumentException("El código interno es obligatorio");
        }
        if (categoryId == null) {
            throw new IllegalArgumentException("La categoría es obligatoria");
        }
        validatePrices(purchasePrice, salePrice);
    }

    /**
     * The scale code a product keeps: null when it has none. Only a product sold by weight has one, and it is digits
     * only, at most 6 (RN-PESO-001). Uniqueness inside the store is checked by the caller.
     */
    private static String scalePluFor(boolean weighed, String scalePlu) {
        String clean = scalePlu == null ? null : scalePlu.trim();
        if (clean == null || clean.isEmpty()) {
            return null;
        }
        if (!weighed) {
            throw new IllegalArgumentException("El código de balanza solo aplica a productos por peso");
        }
        if (!clean.matches("\\d{1,6}")) {
            throw new IllegalArgumentException("El código de balanza debe tener solo dígitos (máximo 6)");
        }
        return clean;
    }

    /**
     * Applies the weight fields of an update. The flag changes only while the product has never moved and has no stock
     * nor presentations: switching it would read its stock as grams instead of units, or the other way around. An absent
     * flag or code keeps the current one; a blank code removes it.
     */
    private void applyWeight(Product product, UpdateProductCommand command) {
        boolean weighed = command.soldByWeight() != null ? command.soldByWeight() : product.isSoldByWeight();
        if (weighed != product.isSoldByWeight()) {
            if (product.getQuantityAvailable() != 0 || inventoryFacade.hasMovements(product.getId())) {
                throw new IllegalArgumentException("No se puede cambiar la venta por peso de un producto que ya tiene stock, "
                        + "ventas, compras o movimientos de inventario: crea otro producto");
            }
            if (weighed && presentations.anyFor(product.getStoreId(), product.getId())) {
                throw new IllegalArgumentException("Un producto por peso no puede tener presentaciones");
            }
            if (weighed) {
                weightChangeValidators.forEach(v -> v.validateBeforeSellingByWeight(product.getId(), product.getName()));
            }
        }
        String requested = command.scalePlu() != null ? command.scalePlu() : (weighed ? product.getScalePlu() : null);
        String scalePlu = scalePluFor(weighed, requested);
        if (scalePlu != null && !scalePlu.equals(product.getScalePlu())
                && productRepository.existsByStoreIdAndScalePlu(product.getStoreId(), scalePlu)) {
            throw new IllegalArgumentException("Ya existe un producto con el código de balanza: " + scalePlu);
        }
        product.setSoldByWeight(weighed);
        product.setScalePlu(scalePlu);
    }

    private void validatePrices(BigDecimal purchasePrice, BigDecimal salePrice) {
        if (purchasePrice == null || purchasePrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El precio de compra no puede ser negativo");
        }
        if (salePrice == null || salePrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El precio de venta no puede ser negativo");
        }
        if (salePrice.compareTo(purchasePrice) < 0) {
            throw new IllegalArgumentException("El precio de venta debe ser mayor o igual al precio de compra (RN-PROD-001)");
        }
    }

    @Override
    @Transactional
    public void updateStock(Long id, int quantityDelta) {
        adjustStock(id, quantityDelta);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void lockStock(java.util.Collection<Long> productIds) {
        Long storeId = TenantContext.getStoreId();
        // An update that changes nothing takes the same row lock as the stock update, on PostgreSQL and on H2.
        productIds.stream().filter(java.util.Objects::nonNull).distinct().sorted().forEach(id -> {
            if (storeId != null) {
                productRepository.adjustStockInStore(id, storeId, 0);
            } else {
                productRepository.adjustStock(id, 0);
            }
        });
    }

    @Override
    @Transactional
    public int adjustStock(Long id, int quantityDelta) {
        Long storeId = TenantContext.getStoreId();
        int updated = storeId != null
                ? productRepository.adjustStockInStore(id, storeId, quantityDelta)
                : productRepository.adjustStock(id, quantityDelta);
        if (updated == 0) {
            // O no existe en el local, o el UPDATE condicionado rechazo dejar el stock negativo.
            Product product = productRepository.findById(id)
                    .filter(p -> storeId == null || p.getStoreId().equals(storeId))
                    .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Producto no encontrado con ID: " + id));
            throw new IllegalArgumentException("No hay suficiente stock para el producto: " + product.getName());
        }
        int stock = productRepository.findStockById(id);
        Long eventStoreId = storeId != null ? storeId : productRepository.findById(id).map(Product::getStoreId).orElse(null);
        if (eventStoreId != null) {
            events.publishEvent(new StockChangedEvent(eventStoreId, id));
        }
        return stock;
    }

    @Override
    @Transactional
    public void updatePrices(Long id, BigDecimal purchasePrice, BigDecimal salePrice) {
        Product product = requireOwnProduct(id);
        validatePrices(purchasePrice, salePrice);
        product.setPurchasePrice(purchasePrice);
        product.setSalePrice(salePrice);
        productRepository.save(product);
    }

    @Override
    @Transactional
    public ProductDto updateMinStock(Long id, int minStock) {
        Product product = requireOwnProduct(id);
        if (minStock < 0) {
            throw new IllegalArgumentException("El stock mínimo no puede ser negativo");
        }
        product.setMinStock(minStock);
        // @DynamicUpdate: solo se escriben min_stock y updated_at, nunca un stock leído antes de una venta concurrente.
        return toDto(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductDto setRevenueTracking(Long id, boolean tracked) {
        Product product = requireOwnProduct(id);
        product.setTrackRevenue(tracked);
        // @DynamicUpdate: solo se escriben track_revenue y updated_at.
        return toDto(productRepository.save(product));
    }

    @Override
    @Transactional
    public void setPinned(Long id, boolean pinned) {
        requireOwnProduct(id);
        pins.setPinned(id, pinned);
    }

    @Override
    @Transactional
    public void updatePurchasePrice(Long id, BigDecimal newPrice) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Producto no encontrado con ID: " + id));
        if (newPrice == null || newPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El precio de compra no puede ser negativo");
        }
        if (product.getSalePrice().compareTo(newPrice) < 0) {
            throw new IllegalArgumentException("El nuevo precio de compra no puede ser mayor que el precio de venta actual: " + product.getSalePrice());
        }
        product.setPurchasePrice(newPrice);
        productRepository.save(product);
    }
}

