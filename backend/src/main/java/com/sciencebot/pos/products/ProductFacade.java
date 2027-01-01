package com.sciencebot.pos.products;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ProductFacade {
    Optional<ProductDto> getById(Long id);
    ProductDto createProduct(CreateProductCommand command);
    ProductDto updateProduct(Long id, UpdateProductCommand command);
    void changeStatus(Long id, boolean active);

    /**
     * Gives an in-store EAN-13 barcode to every product of the current store (active or not) that has none, and
     * returns how many were generated. Products that already have a barcode are never touched.
     */
    int generateMissingBarcodes();
    void deleteProduct(Long id);

    /**
     * URL que tendría en el local actual la foto de un Excel exportado. Vacío si la dirección no es una foto de
     * producto de este sistema. No toca el almacenamiento.
     */
    java.util.Optional<String> importedImageUrl(String sourceUrl);

    /** Deja la foto en la carpeta del local actual (ver {@link #importedImageUrl}); false si ya no existe. */
    boolean importImage(String sourceUrl);
    Page<ProductDto> searchProducts(String search, Long categoryId, Boolean active, Pageable pageable);

    /** Presentaciones (paquete, unidad...) del producto; el stock sigue contándose en unidades base. */
    List<PresentationDto> listPresentations(Long productId);

    /** Una presentación ACTIVA del producto en el local actual; vacío si no existe, está inactiva o es de otro producto. */
    Optional<PresentationDto> findActivePresentation(Long productId, Long presentationId);

    PresentationDto createPresentation(Long productId, SavePresentationCommand command);

    PresentationDto updatePresentation(Long productId, Long presentationId, SavePresentationCommand command);

    void changePresentationStatus(Long productId, Long presentationId, boolean active);

    /** Catálogo activo del local actual para la pantalla de ventas: una sola consulta, sin paginar y solo con lo que el POS usa. */
    List<PosProductDto> listForPos();

    /** Productos del local actual (activos o no) cuyo código interno está en la lista. Coincidencia exacta. */
    List<ProductDto> findByInternalCodes(Collection<String> internalCodes);

    /** Productos del local actual (activos o no) cuyo código de barras está en la lista. Coincidencia exacta. */
    List<ProductDto> findByBarcodes(Collection<String> barcodes);
    void updateStock(Long id, int quantityDelta);

    /**
     * Suma {@code quantityDelta} al stock de forma atomica (sin lost-update) y devuelve el stock resultante.
     * Falla con {@link IllegalArgumentException} si quedaria negativo y con
     * {@link jakarta.persistence.EntityNotFoundException} si el producto no existe en el local.
     */
    int adjustStock(Long id, int quantityDelta);

    /**
     * Locks the rows of these products until the current transaction ends, always in ascending id order. Every
     * transaction that writes several products calls it before its first write, so two of them listing the same
     * products in a different order wait for each other instead of deadlocking. Null and unknown ids are ignored.
     */
    void lockStock(java.util.Collection<Long> productIds);
    void updatePurchasePrice(Long id, java.math.BigDecimal newPrice);

    /** Cambia costo y precio de venta de un producto del local actual; el precio no puede ser menor que el costo. */
    void updatePrices(Long id, java.math.BigDecimal purchasePrice, java.math.BigDecimal salePrice);

    /** Cambia solo el stock mínimo (umbral de la alerta de stock bajo) de un producto del local actual; no puede ser negativo. */
    ProductDto updateMinStock(Long id, int minStock);

    /** Marca o desmarca un producto del local actual para ver en Ventas cuánto ha generado; no toca stock ni precios. */
    ProductDto setRevenueTracking(Long id, boolean tracked);

    /** Pins or unpins a product of the current store on the signed-in user's POS screen; nobody else sees it. */
    void setPinned(Long id, boolean pinned);

    /**
     * Registra un lote de {@code quantity} unidades con su vencimiento para un producto del local actual. Lo usan
     * {@code inventory} y {@code purchases} al registrar una entrada: el stock ya subió, así que no se valida contra
     * las unidades sin fecha. {@code lotCode} es opcional (máx. 50). La fecha pasada se acepta; más de 20 años, no.
     */
    void addLot(Long productId, int quantity, LocalDate expirationDate, String lotCode);

    /** Lotes que todavía tienen unidades (del que vence primero al último) y cuántas unidades del stock no tienen fecha. */
    ProductLotsDto listLots(Long productId);

    /**
     * Le pone fecha a stock que ya estaba sin ella: crea un lote sin mover stock. Falla con
     * {@link IllegalArgumentException} si {@code quantity} supera las unidades sin fecha.
     */
    void assignLot(Long productId, int quantity, LocalDate expirationDate, String lotCode);

    /**
     * Corrige la fecha, el código y, si {@code quantity} no es null, las unidades de un lote (las unidades que quedan
     * en él). El stock del producto no cambia: subir las unidades las toma de las unidades sin fecha (falla con
     * {@link IllegalArgumentException} si no alcanzan) y bajarlas las devuelve a ese grupo.
     */
    void updateLot(Long productId, Long lotId, LocalDate expirationDate, String lotCode, Integer quantity);

    /** Quita un lote; el stock no cambia y las unidades que le quedaban pasan a "sin fecha". */
    void deleteLot(Long productId, Long lotId);

    /**
     * Fija en los lotes lo que ya se vendió: borra los lotes agotados y deja en cada lote parcial solo las unidades
     * que le quedan. {@code inventory} lo llama antes de cualquier movimiento que suba el stock, para que una subida
     * posterior no "reviva" unidades de un lote que ya se había vendido. Es idempotente.
     */
    void consolidateLots(Long productId);
}
