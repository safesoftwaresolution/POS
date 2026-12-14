package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.products.CreateProductCommand;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.purchaseimports.ConfirmInvoiceCommand;
import com.sciencebot.pos.purchaseimports.ConfirmInvoiceCommand.Item;
import com.sciencebot.pos.purchaseimports.ConfirmInvoiceCommand.NewProduct;
import com.sciencebot.pos.purchaseimports.ConfirmInvoiceCommand.NewSupplier;
import com.sciencebot.pos.purchaseimports.InvoiceCostsCommand;
import com.sciencebot.pos.purchaseimports.InvoiceCostsDto;
import com.sciencebot.pos.purchaseimports.InvoiceDraftDto;
import com.sciencebot.pos.purchaseimports.InvoicePhoto;
import com.sciencebot.pos.purchaseimports.internal.entities.InvoiceEvidencePhoto;
import com.sciencebot.pos.purchaseimports.internal.entities.OrphanInvoiceFile;
import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseInvoiceAudit;
import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseLineAlias;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;
import com.sciencebot.pos.purchaseimports.internal.repositories.OrphanInvoiceFileRepository;
import com.sciencebot.pos.purchaseimports.internal.repositories.PurchaseInvoiceAuditRepository;
import com.sciencebot.pos.purchaseimports.internal.repositories.PurchaseLineAliasRepository;
import com.sciencebot.pos.purchases.CreatePurchaseCommand;
import com.sciencebot.pos.purchases.CreatePurchaseItemCommand;
import com.sciencebot.pos.purchases.PurchaseDto;
import com.sciencebot.pos.purchases.PurchaseFacade;
import com.sciencebot.pos.storage.PrivateStorageFacade;
import com.sciencebot.pos.suppliers.CreateSupplierCommand;
import com.sciencebot.pos.suppliers.SupplierFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Registers a reviewed invoice. The photos go to private storage first, outside any transaction; then new
 * products, the purchase, the remembered lines and the evidence are saved in one transaction. If that fails,
 * the uploaded photos are removed, but only once it is certain that nothing committed refers to them.
 */
@Service
@ConditionalOnProperty(name = "purchase-imports.enabled", havingValue = "true")
class InvoiceConfirmationService {
    private static final Logger log = LoggerFactory.getLogger(InvoiceConfirmationService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int MAX_UNITS = 1_000_000;
    private static final BigDecimal MAX_AMOUNT = BigDecimal.valueOf(2_000_000_000L);
    private static final BigDecimal MAX_TAX_RATE = BigDecimal.valueOf(100);

    private final ReadingTokens tokens;
    private final ImportSettings settings;
    private final ProductFacade products;
    private final PurchaseFacade purchases;
    private final PrivateStorageFacade storage;
    private final PurchaseInvoiceAuditRepository audits;
    private final PurchaseLineAliasRepository aliases;
    private final OrphanInvoiceFileRepository orphans;
    private final InvoiceMatcher matcher;
    private final SupplierFacade suppliers;
    private final TransactionTemplate transaction;

    InvoiceConfirmationService(ReadingTokens tokens, ImportSettings settings, ProductFacade products,
            PurchaseFacade purchases, PrivateStorageFacade storage, PurchaseInvoiceAuditRepository audits,
            PurchaseLineAliasRepository aliases, OrphanInvoiceFileRepository orphans,
            PlatformTransactionManager transactionManager, InvoiceMatcher matcher, SupplierFacade suppliers) {
        this.matcher = matcher;
        this.suppliers = suppliers;
        this.tokens = tokens;
        this.settings = settings;
        this.products = products;
        this.purchases = purchases;
        this.storage = storage;
        this.audits = audits;
        this.aliases = aliases;
        this.orphans = orphans;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** A line ready to enter stock. */
    private record PricedItem(Item item, int units, int unitsPerPackage, BigDecimal unitCost) {}

    private record Reprice(BigDecimal unitCost, BigDecimal salePrice) {}

    private record Confirmed(PurchaseDto purchase, List<String> keys) {}

    PurchaseDto confirm(Long storeId, ConfirmInvoiceCommand command, List<InvoicePhoto> photos,
            String idempotencyKey) {
        String key = idempotencyKey == null ? "" : idempotencyKey.strip();
        if (key.isEmpty() || key.length() > 80) {
            throw new IllegalArgumentException("Falta la clave de idempotencia (máximo 80 caracteres)");
        }
        Optional<Confirmed> previous = committed(storeId, key);
        if (previous.isPresent()) {
            return previous.get().purchase();
        }

        InvoiceDraftDto reading = tokens.verify(storeId, command.readingToken());
        List<InvoiceReader.Photo> valid = InvoicePhotos.validate(photos);
        List<String> hashes = valid.stream().map(photo -> InvoicePhotos.sha256(photo.content())).toList();
        if (!hashes.equals(reading.photoHashes())) {
            throw new IllegalArgumentException("Las fotos no son las que se leyeron: vuelve a leerlas");
        }
        boolean costIncludesTax = settings.costIncludesTax(storeId);
        if (!Boolean.valueOf(costIncludesTax).equals(command.costIncludesTax())) {
            throw new IllegalStateException("La regla de costo de la tienda cambió: revisa la factura de nuevo");
        }
        List<PricedItem> priced = price(command, costIncludesTax);
        Map<Long, Reprice> repriced = reprice(command.items(), priced);
        String invoiceNumber = invoiceNumber(command.invoiceNumber());
        validateSupplier(command);
        if (invoiceNumber != null && command.supplierId() != null
                && purchases.findBySupplierInvoice(command.supplierId(), invoiceNumber).isPresent()) {
            throw new IllegalStateException("Esta factura ya está registrada para el proveedor");
        }
        if (!storage.isAvailable()) {
            throw new IllegalStateException("El almacenamiento privado de archivos no está configurado");
        }

        List<InvoiceEvidencePhoto> evidence = upload(storeId, valid, hashes);
        List<String> keys = evidence.stream().map(InvoiceEvidencePhoto::getStorageKey).toList();
        try {
            return transaction.execute(status -> save(storeId, command, invoiceNumber, key, costIncludesTax,
                    priced, repriced, reading, evidence));
        } catch (RuntimeException failure) {
            return recover(storeId, key, keys, failure);
        }
    }

    private PurchaseDto save(Long storeId, ConfirmInvoiceCommand command, String invoiceNumber, String key,
            boolean costIncludesTax, List<PricedItem> priced, Map<Long, Reprice> repriced, InvoiceDraftDto reading,
            List<InvoiceEvidencePhoto> evidence) {
        if (purchases.findByIdempotencyKey(key).isPresent()) {
            throw new IllegalStateException("La clave de idempotencia ya se usó en otra compra");
        }
        Long supplierId = command.supplierId() != null ? command.supplierId() : createSupplier(command.newSupplier());
        // The reprices below write products in map order: lock them all first (see ProductFacade.lockStock).
        products.lockStock(priced.stream().map(line -> line.item().productId()).toList());
        // The typed sale prices go first: the purchase rejects a cost above the sale price.
        repriced.forEach((productId, price) ->
                products.updatePrices(productId, price.unitCost(), price.salePrice()));
        var lines = new ArrayList<CreatePurchaseItemCommand>();
        var remembered = new LinkedHashMap<String, Map.Entry<Long, Integer>>();
        for (PricedItem line : priced) {
            Item item = line.item();
            Long productId = item.productId() != null ? item.productId() : create(item, line.unitCost());
            lines.add(new CreatePurchaseItemCommand(productId, line.units(), line.unitCost(),
                    item.expirationDate(), item.lotCode()));
            String description = TextKey.of(item.description());
            if (!description.isEmpty()) {
                remembered.put(description, Map.entry(productId, line.unitsPerPackage()));
            }
        }
        PurchaseDto purchase = purchases.registerPurchase(
                new CreatePurchaseCommand(supplierId, invoiceNumber, lines), key);
        remember(storeId, supplierId, remembered);

        var audit = new PurchaseInvoiceAudit();
        audit.setStoreId(storeId);
        audit.setPurchaseId(purchase.id());
        audit.setConfirmedBy(SecurityContextHolder.getContext().getAuthentication().getName());
        audit.setCostIncludesTax(costIncludesTax);
        audit.setReadingJson(JSON.writeValueAsString(reading));
        audit.setConfirmedJson(JSON.writeValueAsString(withoutToken(command)));
        audit.setPhotos(new ArrayList<>(evidence));
        audits.saveAndFlush(audit);
        return purchase;
    }

    private static ConfirmInvoiceCommand withoutToken(ConfirmInvoiceCommand command) {
        return new ConfirmInvoiceCommand(null, command.supplierId(), command.invoiceNumber(),
                command.costIncludesTax(), command.amountsIncludeTax(), command.invoiceDiscount(), command.items(),
                command.newSupplier());
    }

    /** Either an existing supplier or the complete data of one that does not look registered yet. */
    private void validateSupplier(ConfirmInvoiceCommand command) {
        NewSupplier supplier = command.newSupplier();
        if ((command.supplierId() == null) == (supplier == null)) {
            throw new IllegalArgumentException("Elige un proveedor o crea uno nuevo");
        }
        if (supplier == null) {
            return;
        }
        if (isBlank(supplier.companyName()) || isBlank(supplier.taxId()) || supplier.companyName().strip().length() > 100
                || supplier.taxId().strip().length() > 50) {
            throw new IllegalArgumentException("El proveedor nuevo necesita nombre (hasta 100) y NIT (hasta 50)");
        }
        matcher.alreadyRegistered(supplier.companyName(), supplier.taxId()).ifPresent(found -> {
            throw new IllegalStateException("Ya existe el proveedor \"" + found.companyName() + "\""
                    + (found.active() ? ": elígelo en la lista" : ", pero está inactivo"));
        });
    }

    private Long createSupplier(NewSupplier supplier) {
        return suppliers.createSupplier(new CreateSupplierCommand(supplier.companyName().strip(),
                supplier.taxId().strip(), null, null, null, null)).id();
    }

    /** The stock of a new product comes only from the purchase, so it is born with none. */
    private Long create(Item item, BigDecimal unitCost) {
        NewProduct product = item.newProduct();
        return products.createProduct(new CreateProductCommand(product.internalCode(), product.barcode(),
                product.name(), product.categoryId(), product.subcategoryId(), unitCost, product.salePrice(),
                0, 0, null, null, item.taxRate(), null, null)).id();
    }

    private void remember(Long storeId, Long supplierId, Map<String, Map.Entry<Long, Integer>> lines) {
        if (lines.isEmpty()) {
            return;
        }
        var existing = new HashMap<String, PurchaseLineAlias>();
        aliases.findByStoreIdAndSupplierIdAndDescriptionKeyIn(storeId, supplierId, lines.keySet())
                .forEach(alias -> existing.put(alias.getDescriptionKey(), alias));
        lines.forEach((description, target) -> {
            PurchaseLineAlias alias = existing.getOrDefault(description, new PurchaseLineAlias());
            alias.setStoreId(storeId);
            alias.setSupplierId(supplierId);
            alias.setDescriptionKey(description);
            alias.setProductId(target.getKey());
            alias.setUnitsPerPackage(target.getValue());
            aliases.save(alias);
        });
    }

    /**
     * The cost of each line of a review that may still be incomplete: a line gets null while it cannot be
     * calculated. It shares the arithmetic of the confirmation, so what is shown is what gets saved.
     */
    InvoiceCostsDto preview(InvoiceCostsCommand command, boolean costIncludesTax) {
        List<Item> items = command.items();
        requireLines(items);
        var result = new ArrayList<BigDecimal>(Collections.nCopies(items.size(), (BigDecimal) null));
        var unknown = new InvoiceCostsDto(costIncludesTax, result, null);
        if (command.amountsIncludeTax() == null) {
            return unknown;
        }
        BigDecimal invoiceDiscount = command.invoiceDiscount() == null ? BigDecimal.ZERO : command.invoiceDiscount();
        var nets = new ArrayList<BigDecimal>();
        boolean complete = true;
        for (Item item : items) {
            BigDecimal net = BigDecimal.ZERO;
            try {
                net = netAmount(item);
                complete &= item.excluded() || item.amount() != null;
            } catch (IllegalArgumentException invalid) {
                complete = false;
            }
            nets.add(net);
        }
        // An invoice discount is split among every line: one unknown value would change all the shares.
        BigDecimal total = nets.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (invoiceDiscount.signum() < 0
                || (invoiceDiscount.signum() > 0 && (!complete || invoiceDiscount.compareTo(total) > 0))) {
            return unknown;
        }
        List<BigDecimal> shares = CostCalculator.spread(invoiceDiscount, nets);
        BigDecimal purchaseTotal = BigDecimal.ZERO;
        int missing = 0;
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (item.excluded()) {
                continue;
            }
            if (item.amount() == null) {
                missing++;
                continue;
            }
            try {
                netAmount(item);
                PricedItem line = cost(item, nets.get(i).subtract(shares.get(i)), command.amountsIncludeTax(),
                        costIncludesTax, "");
                result.set(i, line.unitCost());
                // Same sum as the purchase: rounded unit cost times units.
                purchaseTotal = purchaseTotal.add(line.unitCost().multiply(BigDecimal.valueOf(line.units())));
            } catch (IllegalArgumentException incomplete) {
                // The review is still being filled in; the confirmation explains what is wrong.
                missing++;
            }
        }
        boolean receivesSomething = items.stream().anyMatch(item -> !item.excluded());
        return new InvoiceCostsDto(costIncludesTax, result,
                missing == 0 && receivesSomething ? purchaseTotal : null);
    }

    private static void requireLines(List<Item> items) {
        if (items == null || items.isEmpty() || items.size() > DraftNormalizer.MAX_LINES
                || items.stream().anyMatch(java.util.Objects::isNull)) {
            throw new IllegalArgumentException("La factura debe tener entre 1 y " + DraftNormalizer.MAX_LINES
                    + " líneas");
        }
    }

    private static PricedItem cost(Item item, BigDecimal netAmount, boolean amountsIncludeTax,
            boolean costIncludesTax, String label) {
        if (item.taxRate() != null
                && (item.taxRate().signum() < 0 || item.taxRate().compareTo(MAX_TAX_RATE) > 0)) {
            throw new IllegalArgumentException(label + "el IVA debe estar entre 0 y 100");
        }
        int quantity = wholeNumber(item.quantity(), label + "la cantidad");
        int perPackage = item.unitsPerPackage() == null ? 1
                : wholeNumber(item.unitsPerPackage(), label + "las unidades por empaque");
        if ((long) quantity * perPackage > MAX_UNITS) {
            throw new IllegalArgumentException(label + "son demasiadas unidades");
        }
        BigDecimal unitCost = CostCalculator.unitCost(netAmount, amountsIncludeTax, costIncludesTax,
                item.taxRate(), quantity * perPackage);
        return new PricedItem(item, quantity * perPackage, perPackage, unitCost);
    }

    /**
     * Every cost of an existing product must stay at or below its sale price, either the current one or the one
     * typed in the review. Checked before uploading anything, so the person can fix it in the same review.
     *
     * @return the typed sale prices, each with the highest cost of that product
     */
    private Map<Long, Reprice> reprice(List<Item> items, List<PricedItem> priced) {
        var typed = new HashMap<Long, BigDecimal>();
        for (PricedItem line : priced) {
            Long productId = line.item().productId();
            BigDecimal salePrice = line.item().newSalePrice();
            if (salePrice == null) {
                continue;
            }
            String label = label(items, line.item());
            if (productId == null) {
                throw new IllegalArgumentException(label + "el precio de un producto nuevo va en sus datos");
            }
            if (salePrice.signum() < 0 || salePrice.compareTo(MAX_AMOUNT) > 0) {
                throw new IllegalArgumentException(label + "revisa el precio de venta");
            }
            BigDecimal other = typed.put(productId, salePrice);
            if (other != null && other.compareTo(salePrice) != 0) {
                throw new IllegalArgumentException(label + "el mismo producto tiene dos precios de venta distintos");
            }
        }
        var repriced = new LinkedHashMap<Long, Reprice>();
        for (PricedItem line : priced) {
            Long productId = line.item().productId();
            if (productId == null) {
                continue;
            }
            ProductDto current = products.getById(productId).orElse(null);
            // A photo line reads units, a weighed product counts grams (weighed-products.md).
            if (current != null && current.soldByWeight()) {
                throw new IllegalArgumentException(label(items, line.item()) + current.name()
                        + " se vende por peso: regístralo en Compras");
            }
            BigDecimal salePrice = typed.containsKey(productId) ? typed.get(productId)
                    : current == null ? null : current.salePrice();
            if (salePrice != null && salePrice.compareTo(line.unitCost()) < 0) {
                throw new IllegalArgumentException(label(items, line.item()) + "el precio de venta ("
                        + salePrice.toPlainString() + ") queda por debajo del costo ("
                        + line.unitCost().toPlainString() + "): escribe uno nuevo");
            }
            if (typed.containsKey(productId)) {
                repriced.merge(productId, new Reprice(line.unitCost(), salePrice),
                        (a, b) -> a.unitCost().compareTo(b.unitCost()) >= 0 ? a : b);
            }
        }
        return repriced;
    }

    /** Position in the invoice, by identity: two lines may carry the same data. */
    private static String label(List<Item> items, Item item) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i) == item) {
                return "Línea " + (i + 1) + ": ";
            }
        }
        return "";
    }

    private List<PricedItem> price(ConfirmInvoiceCommand command, boolean costIncludesTax) {
        List<Item> items = command.items();
        requireLines(items);
        if (command.amountsIncludeTax() == null) {
            throw new IllegalArgumentException("Indica si los valores de la factura incluyen IVA");
        }
        // Excluded lines may come without a value; they only weigh in the invoice discount.
        List<BigDecimal> nets = items.stream().map(InvoiceConfirmationService::netAmount).toList();
        BigDecimal invoiceDiscount = command.invoiceDiscount() == null ? BigDecimal.ZERO : command.invoiceDiscount();
        if (invoiceDiscount.signum() < 0) {
            throw new IllegalArgumentException("El descuento no puede ser negativo");
        }
        List<BigDecimal> shares = CostCalculator.spread(invoiceDiscount, nets);

        var priced = new ArrayList<PricedItem>();
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            if (item.excluded()) {
                if (item.newSalePrice() != null) {
                    throw new IllegalArgumentException("Línea " + (i + 1)
                            + ": no puede cambiar el precio de venta porque no entra al inventario");
                }
                continue;
            }
            String label = "Línea " + (i + 1) + ": ";
            if ((item.productId() == null) == (item.newProduct() == null)) {
                throw new IllegalArgumentException(label + "elige un producto o crea uno nuevo");
            }
            if (item.amount() == null) {
                throw new IllegalArgumentException(label + "escribe el valor de la línea");
            }
            PricedItem line = cost(item, nets.get(i).subtract(shares.get(i)), command.amountsIncludeTax(),
                    costIncludesTax, label);
            validateNewProduct(item.newProduct(), line.unitCost(), label);
            priced.add(line);
        }
        if (priced.isEmpty()) {
            throw new IllegalArgumentException("No hay líneas para ingresar al inventario");
        }
        return priced;
    }

    private static void validateNewProduct(NewProduct product, BigDecimal unitCost, String label) {
        if (product == null) {
            return;
        }
        if (isBlank(product.internalCode()) || isBlank(product.name()) || product.categoryId() == null
                || product.salePrice() == null) {
            throw new IllegalArgumentException(label
                    + "el producto nuevo necesita código interno, nombre, categoría y precio de venta");
        }
        if (product.salePrice().compareTo(unitCost) < 0) {
            throw new IllegalArgumentException(label
                    + "el precio de venta no puede ser menor que el costo (" + unitCost.toPlainString() + ")");
        }
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static BigDecimal netAmount(Item item) {
        BigDecimal amount = item.amount() == null ? BigDecimal.ZERO : item.amount();
        BigDecimal discount = item.discount() == null ? BigDecimal.ZERO : item.discount();
        if (amount.signum() < 0 || amount.compareTo(MAX_AMOUNT) > 0 || discount.signum() < 0
                || discount.compareTo(amount) > 0) {
            throw new IllegalArgumentException("Revisa los valores y descuentos de las líneas");
        }
        return amount.subtract(discount);
    }

    /** Never rounds: a fraction is an error the person has to solve. */
    private static int wholeNumber(BigDecimal value, String what) {
        if (value == null || value.stripTrailingZeros().scale() > 0 || value.signum() <= 0
                || value.compareTo(BigDecimal.valueOf(MAX_UNITS)) > 0) {
            throw new IllegalArgumentException(what + " debe ser un número entero mayor que cero");
        }
        return value.intValueExact();
    }

    private static String invoiceNumber(String value) {
        if (isBlank(value)) {
            return null;
        }
        String clean = value.strip();
        if (clean.length() > 50) {
            throw new IllegalArgumentException("El número de factura admite hasta 50 caracteres");
        }
        return clean;
    }

    private List<InvoiceEvidencePhoto> upload(Long storeId, List<InvoiceReader.Photo> photos, List<String> hashes) {
        var stored = new ArrayList<InvoiceEvidencePhoto>();
        try {
            for (int i = 0; i < photos.size(); i++) {
                InvoiceReader.Photo photo = photos.get(i);
                String storageKey = storage.store(photo.content(), photo.mimeType(),
                        "purchase-invoices/store-" + storeId);
                stored.add(new InvoiceEvidencePhoto(storageKey, hashes.get(i), photo.mimeType(),
                        photo.content().length));
            }
            return stored;
        } catch (RuntimeException failure) {
            discard(storeId, stored.stream().map(InvoiceEvidencePhoto::getStorageKey).toList());
            throw failure;
        }
    }

    /** The purchase committed under this key, with the files its evidence refers to. */
    private Optional<Confirmed> committed(Long storeId, String key) {
        return transaction.execute(status -> purchases.findByIdempotencyKey(key).map(purchase -> {
            PurchaseInvoiceAudit audit = audits.findByStoreIdAndPurchaseId(storeId, purchase.id())
                    .orElseThrow(() -> new IllegalStateException(
                            "La clave de idempotencia ya se usó en otra compra"));
            return new Confirmed(purchase,
                    audit.getPhotos().stream().map(InvoiceEvidencePhoto::getStorageKey).toList());
        }));
    }

    private PurchaseDto recover(Long storeId, String key, List<String> uploaded, RuntimeException failure) {
        Optional<Confirmed> winner;
        try {
            winner = committed(storeId, key);
        } catch (RuntimeException unknown) {
            // The outcome is unknown: deleting could destroy the evidence of a committed purchase.
            uploaded.forEach(storageKey -> recordOrphan(storeId, storageKey));
            throw failure;
        }
        if (winner.isPresent()) {
            // Either this transaction did commit, or a concurrent resend of the same request did.
            discard(storeId, uploaded.stream().filter(k -> !winner.get().keys().contains(k)).toList());
            return winner.get().purchase();
        }
        discard(storeId, uploaded);
        throw failure;
    }

    private void discard(Long storeId, List<String> keys) {
        for (String storageKey : keys) {
            try {
                storage.delete(storageKey);
            } catch (RuntimeException failure) {
                recordOrphan(storeId, storageKey);
            }
        }
    }

    private void recordOrphan(Long storeId, String storageKey) {
        log.error("Purchase invoice file pending cleanup for store {}: {}", storeId, storageKey);
        try {
            var orphan = new OrphanInvoiceFile();
            orphan.setStoreId(storeId);
            orphan.setStorageKey(storageKey);
            orphans.save(orphan);
        } catch (RuntimeException failure) {
            log.error("Could not record the pending file: {}", failure.getClass().getName());
        }
    }
}
