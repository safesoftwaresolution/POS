package com.sciencebot.pos.sales.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.sales.*;
import com.sciencebot.pos.sales.internal.entities.SalePayment;
import com.sciencebot.pos.settings.SettingsFacade;
import com.sciencebot.pos.sales.internal.entities.Sale;
import com.sciencebot.pos.sales.internal.entities.SaleItem;
import com.sciencebot.pos.sales.internal.entities.SaleReturn;
import com.sciencebot.pos.sales.internal.entities.SaleReturnItem;
import com.sciencebot.pos.sales.internal.repositories.SaleItemRepository;
import com.sciencebot.pos.sales.internal.repositories.SaleRepository;
import com.sciencebot.pos.sales.internal.repositories.SaleReturnRepository;
import com.sciencebot.pos.sales.internal.mappers.SaleMapper;
import com.sciencebot.pos.sales.internal.mappers.SaleReturnMapper;
import com.sciencebot.pos.cashregister.CashRegisterFacade;
import com.sciencebot.pos.combos.ComboComponentDto;
import com.sciencebot.pos.combos.ComboDto;
import com.sciencebot.pos.combos.ComboFacade;
import com.sciencebot.pos.promotions.ProductPromotionPriceDto;
import com.sciencebot.pos.promotions.PromotionFacade;
import com.sciencebot.pos.sales.internal.entities.SaleItemComponent;
import com.sciencebot.pos.credit.CreditFacade;
import com.sciencebot.pos.customers.CreateCustomerCommand;
import com.sciencebot.pos.customers.CustomerFacade;
import com.sciencebot.pos.customers.CustomerDto;
import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.WeightPricing;
import com.sciencebot.pos.services.ServiceDto;
import com.sciencebot.pos.services.ServiceFacade;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.users.UserFacade;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityNotFoundException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class SaleServiceImpl implements SaleFacade {

    private static final String GENERAL_CUSTOMER_IDENTIFICATION = "9999999999";
    /** Método de pago "Fiado" (valor del tema PAYMENT_METHODS). */
    private static final String CREDIT_PAYMENT_METHOD = "CREDIT";
    private static final String CASH_PAYMENT_METHOD = "CASH";
    private static final String MIXED_PAYMENT_METHOD = "MIXED";
    /** As many parts as a store has payment methods to split a sale between, with a safe ceiling. */
    private static final int MAX_PAYMENT_PARTS = 5;
    /** sale_items.item_name length: the promotion name is added to the line name only when it fits. */
    private static final int ITEM_NAME_MAX_LENGTH = 150;

    private final SaleRepository saleRepository;
    private final SaleItemRepository saleItemRepository;
    private final SaleReturnRepository saleReturnRepository;
    private final SaleMapper saleMapper;
    private final SaleReturnMapper saleReturnMapper;
    private final CustomerFacade customerFacade;
    private final ProductFacade productFacade;
    private final ServiceFacade serviceFacade;
    private final CreditFacade creditFacade;
    private final InventoryFacade inventoryFacade;
    private final UserFacade userFacade;
    private final CashRegisterFacade cashRegisterFacade;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;

    private final SettingsFacade settingsFacade;
    private final ComboFacade comboFacade;
    private final PromotionFacade promotionFacade;

    public SaleServiceImpl(
            SaleRepository saleRepository,
            SaleItemRepository saleItemRepository,
            SaleReturnRepository saleReturnRepository,
            SaleMapper saleMapper,
            SaleReturnMapper saleReturnMapper,
            @Lazy CustomerFacade customerFacade,
            @Lazy ProductFacade productFacade,
            @Lazy ServiceFacade serviceFacade,
            @Lazy CreditFacade creditFacade,
            @Lazy InventoryFacade inventoryFacade,
            @Lazy UserFacade userFacade,
            @Lazy CashRegisterFacade cashRegisterFacade,
            org.springframework.context.ApplicationEventPublisher eventPublisher,
            @Lazy SettingsFacade settingsFacade,
            @Lazy ComboFacade comboFacade,
            @Lazy PromotionFacade promotionFacade
    ) {
        this.comboFacade = comboFacade;
        this.promotionFacade = promotionFacade;
        this.saleRepository = saleRepository;
        this.saleItemRepository = saleItemRepository;
        this.saleReturnRepository = saleReturnRepository;
        this.saleMapper = saleMapper;
        this.saleReturnMapper = saleReturnMapper;
        this.customerFacade = customerFacade;
        this.productFacade = productFacade;
        this.serviceFacade = serviceFacade;
        this.creditFacade = creditFacade;
        this.inventoryFacade = inventoryFacade;
        this.userFacade = userFacade;
        this.cashRegisterFacade = cashRegisterFacade;
        this.eventPublisher = eventPublisher;
        this.settingsFacade = settingsFacade;
    }


    @Override
    @Transactional
    public SaleDto registerSale(CreateSaleCommand command) {
        return registerSale(command, null);
    }

    @Override
    @Transactional
    public SaleDto registerSale(CreateSaleCommand command, String idempotencyKey) {
        final String key = normalizeIdempotencyKey(idempotencyKey);
        final Long storeId = requireCurrentStoreId();

        // Fast-path de idempotencia: un reenvio secuencial (doble clic / reintento) con la
        // misma clave devuelve la venta original sin volver a descontar inventario ni facturar.
        if (key != null) {
            Optional<Sale> existing = saleRepository.findByIdempotencyKey(key)
                    .filter(s -> s.getStoreId().equals(storeId));
            if (existing.isPresent()) {
                if (!sameTicket(existing.get(), command, requestedDiscount(command))) {
                    throw new SaleAlreadyRegisteredException(existing.get().getInvoiceNumber());
                }
                return saleMapper.toDto(existing.get());
            }
        }

        if (command.items() == null || command.items().isEmpty()) {
            throw new IllegalArgumentException("La venta debe contener al menos un producto");
        }
        // Una venta a fiado no recibe dinero: el total pasa a ser deuda del cliente (RN-SALE-006).
        final List<SalePaymentCommand> split = splitPayments(command);
        final String paymentMethod = split.isEmpty() ? normalizePaymentMethod(command.paymentMethod()) : MIXED_PAYMENT_METHOD;
        if (split.isEmpty() && MIXED_PAYMENT_METHOD.equals(normalizePaymentMethod(command.paymentMethod()))) {
            throw new IllegalArgumentException("Una venta mixta necesita al menos dos medios de pago");
        }
        final boolean onCredit = CREDIT_PAYMENT_METHOD.equals(paymentMethod);
        if (!onCredit && (command.cashReceived() == null || command.cashReceived().compareTo(BigDecimal.ZERO) < 0)) {
            throw new IllegalArgumentException("El efectivo recibido no puede ser negativo");
        }
        if (onCredit && command.customerId() == null) {
            throw new IllegalArgumentException("Una venta a fiado necesita un cliente");
        }

        // 1. Resolve customer
        final Long resolvedCustomerId;
        Long customerId = command.customerId();
        if (customerId == null) {
            // El Cliente General es por local: si este local aun no tiene uno (p. ej. recien
            // se registro), se crea automaticamente en lugar de fallar la venta.
            CustomerDto generalCustomer = customerFacade.getOrCreateCustomer(new CreateCustomerCommand(
                    "Cliente General", GENERAL_CUSTOMER_IDENTIFICATION, null, null, null));
            resolvedCustomerId = generalCustomer.id();
        } else {
            final Long lookupId = customerId;
            CustomerDto customer = customerFacade.getById(lookupId)
                    .orElseThrow(() -> new EntityNotFoundException("Cliente no encontrado con ID: " + lookupId));
            if (!customer.active()) {
                throw new IllegalArgumentException("No se pueden realizar ventas a un cliente inactivo");
            }
            if (onCredit && GENERAL_CUSTOMER_IDENTIFICATION.equals(customer.identification())) {
                throw new IllegalArgumentException("No se puede fiar al Cliente General: elige un cliente registrado");
            }
            resolvedCustomerId = customer.id();
        }

        // Get current user
        var auth = SecurityContextHolder.getContext().getAuthentication();
        String username = (auth != null) ? auth.getName() : "admin";
        Long userId = userFacade.findByUsername(username)
                .map(u -> u.id())
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario autenticado"));

        Sale sale = new Sale();
        sale.setStoreId(storeId);
        sale.setCustomerId(resolvedCustomerId);
        sale.setUserId(userId);
        sale.setTotalAmount(BigDecimal.ZERO);
        sale.setCashReceived(onCredit ? BigDecimal.ZERO : command.cashReceived());
        sale.setCashChange(BigDecimal.ZERO);
        sale.setPaymentMethod(paymentMethod);

        // Generate invoice number from database sequence
        Long seq = saleRepository.getNextInvoiceSeq();
        String invoiceNumber = "FACT-" + String.format("%06d", seq);
        sale.setInvoiceNumber(invoiceNumber);

        BigDecimal total = BigDecimal.ZERO;
        List<SaleItem> items = new ArrayList<>();

        lockTicketStock(command.items());

        for (CreateSaleItemCommand itemCommand : command.items()) {
            int targets = (itemCommand.productId() != null ? 1 : 0) + (itemCommand.serviceId() != null ? 1 : 0)
                    + (itemCommand.comboId() != null ? 1 : 0);
            if (targets != 1) {
                throw new IllegalArgumentException("Cada ítem debe indicar un producto, un servicio o un combo (solo uno de los tres)");
            }
            if (itemCommand.quantity() <= 0) {
                throw new IllegalArgumentException("La cantidad debe ser mayor a cero");
            }
            if (itemCommand.productPromotionId() != null && itemCommand.productId() == null) {
                throw new IllegalArgumentException("Una promoción de producto solo se aplica a una línea de producto");
            }

            SaleItem saleItem;
            if (itemCommand.serviceId() != null) {
                saleItem = buildServiceItem(itemCommand);
            } else if (itemCommand.comboId() != null) {
                saleItem = buildComboItem(itemCommand, invoiceNumber);
            } else {
                saleItem = buildProductItem(itemCommand, invoiceNumber);
            }
            saleItem.setSale(sale);
            total = total.add(saleItem.getSubtotal());
            items.add(saleItem);
        }

        BigDecimal discount = discountFor(command, total).add(promotionFor(command));
        if (discount.signum() > 0 && discount.compareTo(total) >= 0) {
            throw new IllegalArgumentException("El descuento total debe ser menor que el total de la venta");
        }
        if (discount.signum() > 0) {
            spreadDiscount(items, total, discount);
            total = total.subtract(discount);
            sale.setDiscountAmount(discount);
        }

        // The cashier charges what the screen shows: if prices moved in between, nothing is recorded (rolls back stock).
        if (command.totalAmount() != null && command.totalAmount().setScale(2, java.math.RoundingMode.HALF_UP)
                .compareTo(total.setScale(2, java.math.RoundingMode.HALF_UP)) != 0) {
            throw new SalePriceChangedException(total);
        }

        // What the cash handed over has to cover: the whole sale, or only the cash part of a split one.
        BigDecimal dueInCash = split.isEmpty() ? total : cashPart(split);
        if (!onCredit && command.cashReceived().compareTo(dueInCash) < 0) {
            throw new IllegalArgumentException("El efectivo recibido (" + command.cashReceived() + ") es insuficiente para cubrir el total (" + dueInCash + ")");
        }
        if (!split.isEmpty()) {
            BigDecimal paid = split.stream().map(SalePaymentCommand::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (paid.compareTo(total) != 0) {
                throw new IllegalArgumentException("Los pagos suman " + paid + " y el total es " + total);
            }
            LocalDateTime takenAt = LocalDateTime.now();
            for (SalePaymentCommand part : split) {
                SalePayment payment = new SalePayment();
                payment.setSale(sale);
                payment.setPaymentMethod(normalizePaymentMethod(part.paymentMethod()));
                payment.setAmount(part.amount());
                payment.setCreatedBy(userId);
                payment.setCreatedAt(takenAt);
                sale.getPayments().add(payment);
            }
            if (dueInCash.signum() == 0) {
                sale.setCashReceived(BigDecimal.ZERO);
            }
        }

        sale.setTotalAmount(total);
        sale.setCashChange(onCredit || (!split.isEmpty() && dueInCash.signum() == 0)
                ? BigDecimal.ZERO : command.cashReceived().subtract(dueInCash));
        sale.setItems(items);
        sale.setIdempotencyKey(key);
        if (onCredit) {
            // The debt before the drawer, as payments, returns and corrections do: see CreditFacade.lockAccounts.
            creditFacade.lockAccounts(List.of(resolvedCustomerId));
        }
        // Links the sale to the seller's open cash session (409 if the store requires one and there is none). It takes
        // the session's row lock until this transaction ends, so a concurrent close cannot miss this sale.
        cashRegisterFacade.attachToOpenSession(userId).ifPresent(sale::setCashSessionId);

        // saveAndFlush fuerza la validacion de la restriccion unica (idempotency_key) ANTES
        // de facturar: si otro reenvio concurrente gano la carrera, la violacion aborta esta
        // transaccion (revirtiendo el descuento de inventario) antes de emitir al proveedor.
        Sale saved = saleRepository.saveAndFlush(sale);
        if (onCredit) {
            // Si el fiado supera el cupo del cliente se lanza una excepción y toda la venta se revierte (incluido el stock).
            creditFacade.registerCharge(resolvedCustomerId, saved.getId(), total, command.creditDueDate());
        }
        SaleDto saleDto = saleMapper.toDto(saved);

        // Publicación desacoplada del evento de dominio para facturación electrónica asíncrona
        eventPublisher.publishEvent(new SaleCompletedEvent(
                saved.getId(),
                saved.getStoreId(),
                saved.getInvoiceNumber(),
                saved.getTotalAmount(),
                Boolean.TRUE.equals(command.sendElectronicInvoice()),
                LocalDateTime.now()
        ));

        return saleDto;
    }


    @Override
    public Optional<SaleDto> findByIdempotencyKey(String idempotencyKey) {
        String key = normalizeIdempotencyKey(idempotencyKey);
        if (key == null) {
            return Optional.empty();
        }
        return saleRepository.findByIdempotencyKey(key)
                .filter(s -> s.getStoreId().equals(TenantContext.getStoreId()))
                .map(saleMapper::toDto);
    }

    @Override
    public Optional<SaleDto> getById(Long id) {
        return saleRepository.findById(id)
                .filter(s -> s.getStoreId().equals(TenantContext.getStoreId()))
                .filter(s -> isVisibleToCurrentUser(s))
                .map(saleMapper::toDto);
    }

    /** Línea de producto: valida stock (RN-INV-001) y descuenta inventario con un movimiento VENTA. */
    private SaleItem buildProductItem(CreateSaleItemCommand itemCommand, String invoiceNumber) {
        ProductDto product = productFacade.getById(itemCommand.productId())
                .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + itemCommand.productId()));
        if (!product.active()) {
            throw new IllegalArgumentException("El producto " + product.name() + " está inactivo y no se puede vender");
        }
        // Sold by weight: the quantity is grams (1 g – 100 kg) and the price is per kilo (weighed-products.md, RN-PESO-002).
        if (product.soldByWeight()) {
            if (itemCommand.presentationId() != null) {
                throw new IllegalArgumentException("Un producto por peso no se vende por presentación");
            }
            WeightPricing.requireValidWeight(itemCommand.quantity());
        }
        // Presentación (paquete...): el precio y las unidades por presentación salen del servidor, nunca del cliente.
        PresentationDto presentation = null;
        if (itemCommand.presentationId() != null) {
            presentation = productFacade.findActivePresentation(itemCommand.productId(), itemCommand.presentationId())
                    .orElseThrow(() -> new IllegalArgumentException("La presentación no existe o está inactiva para el producto " + product.name()));
        }
        int perPresentation = presentation == null ? 1 : presentation.unitsPerPresentation();
        int units;
        try {
            units = Math.multiplyExact(itemCommand.quantity(), perPresentation);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("La cantidad es demasiado grande para el producto " + product.name());
        }
        if (product.quantityAvailable() < units) {
            throw new IllegalArgumentException("Stock insuficiente para el producto: " + product.name() + " (Disponible: "
                    + product.quantityAvailable() + (product.soldByWeight() ? " g)" : " unidades)"));
        }

        // Register movement in Inventory module (descuenta stock internamente, siempre en unidades sueltas)
        inventoryFacade.registerMovement(itemCommand.productId(), "VENTA", units, "Venta registrada Factura: " + invoiceNumber);

        BigDecimal unitPrice = presentation == null ? product.salePrice() : presentation.salePrice();
        String itemName = presentation == null ? product.name() : product.name() + " — " + presentation.name();
        // Product promotion: a fixed price valid today for exactly this product and presentation. The server takes the
        // price from it and the line keeps its name and the regular price it replaced (receipt and invoice show it).
        ProductPromotionPriceDto promotion = null;
        BigDecimal regularPrice = null;
        if (itemCommand.productPromotionId() != null) {
            if (product.soldByWeight()) {
                throw new IllegalArgumentException("Un producto por peso no admite promociones de precio fijo");
            }
            promotion = promotionFacade.priceForSale(itemCommand.productPromotionId(), product.id(),
                    presentation == null ? null : presentation.id());
            regularPrice = unitPrice;
            unitPrice = promotion.price();
            String tagged = itemName + " (" + promotion.name() + ")";
            if (tagged.length() <= ITEM_NAME_MAX_LENGTH) {
                itemName = tagged;
            }
        }
        SaleItem saleItem = priced(SaleItemType.PRODUCT, itemName, unitPrice, product.taxRate(), itemCommand.quantity(),
                product.soldByWeight());
        saleItem.setProductId(itemCommand.productId());
        saleItem.setUnits(units);
        if (promotion != null) {
            saleItem.setProductPromotionId(promotion.id());
            saleItem.setPromotionName(promotion.name());
            saleItem.setRegularUnitPrice(regularPrice);
        }
        if (presentation != null) {
            saleItem.setPresentationId(presentation.id());
            saleItem.setPresentationName(presentation.name());
            saleItem.setUnitMeasureCode(presentation.unitMeasureCode());
        }
        return saleItem;
    }

    /** Every product the ticket moves, combo components included, locked in one order before the first one moves. */
    private void lockTicketStock(List<CreateSaleItemCommand> items) {
        List<Long> productIds = new ArrayList<>();
        for (CreateSaleItemCommand item : items) {
            if (item.productId() != null) {
                productIds.add(item.productId());
            } else if (item.comboId() != null) {
                comboFacade.getById(item.comboId())
                        .ifPresent(combo -> combo.components().forEach(c -> productIds.add(c.productId())));
            }
        }
        productFacade.lockStock(productIds);
    }

    /** Línea de servicio: no tiene stock, así que no valida existencias ni mueve inventario. */
    private SaleItem buildServiceItem(CreateSaleItemCommand itemCommand) {
        ServiceDto service = serviceFacade.getById(itemCommand.serviceId())
                .orElseThrow(() -> new EntityNotFoundException("Servicio no encontrado con ID: " + itemCommand.serviceId()));
        if (!service.active()) {
            throw new IllegalArgumentException("El servicio " + service.name() + " está inactivo y no se puede vender");
        }

        SaleItem saleItem = priced(SaleItemType.SERVICE, service.name(), service.price(), service.taxRate(), itemCommand.quantity());
        saleItem.setServiceId(itemCommand.serviceId());
        saleItem.setUnitMeasureCode(service.unitMeasureCode());
        saleItem.setUnspscCode(service.unspscCode());
        return saleItem;
    }

    /**
     * Línea de combo: UNA línea con el nombre, el precio y el IVA del combo (RN-COMBO-005). Descuenta el stock de cada
     * componente con el mismo movimiento VENTA (UPDATE atómico); si uno no alcanza, la excepción revierte toda la venta.
     * Guarda una copia de lo que movió cada producto para devoluciones y reportes.
     */
    private SaleItem buildComboItem(CreateSaleItemCommand itemCommand, String invoiceNumber) {
        if (itemCommand.presentationId() != null) {
            throw new IllegalArgumentException("Una línea de combo no lleva presentación: la traen sus productos");
        }
        ComboDto combo = comboFacade.getById(itemCommand.comboId())
                .orElseThrow(() -> new EntityNotFoundException("Combo no encontrado con ID: " + itemCommand.comboId()));
        if (!combo.active()) {
            throw new IllegalArgumentException("El combo " + combo.name() + " está inactivo y no se puede vender");
        }
        if (!combo.sellable()) {
            throw new IllegalArgumentException("El combo " + combo.name()
                    + " tiene productos o presentaciones inactivos y no se puede vender");
        }

        SaleItem saleItem = priced(SaleItemType.COMBO, combo.name(), combo.salePrice(), combo.taxRate(), itemCommand.quantity());
        saleItem.setComboId(combo.id());
        for (ComboComponentDto component : combo.components()) {
            int units;
            try {
                units = Math.multiplyExact(itemCommand.quantity(), Math.multiplyExact(component.quantity(), component.unitsPerPresentation()));
            } catch (ArithmeticException e) {
                throw new IllegalArgumentException("La cantidad es demasiado grande para el combo " + combo.name());
            }
            inventoryFacade.registerMovement(component.productId(), "VENTA", units,
                    "Venta registrada Factura: " + invoiceNumber + " (combo " + combo.name() + ")");
            SaleItemComponent sold = new SaleItemComponent();
            sold.setSaleItem(saleItem);
            sold.setProductId(component.productId());
            sold.setPresentationId(component.presentationId());
            sold.setUnits(units);
            saleItem.getComponents().add(sold);
        }
        return saleItem;
    }

    /** Precio con IVA incluido: el impuesto se desglosa del subtotal. */
    private static SaleItem priced(SaleItemType type, String name, BigDecimal unitPrice, BigDecimal rate, int quantity) {
        return priced(type, name, unitPrice, rate, quantity, false);
    }

    /** Same, for a product that may be sold by weight: grams at a price per kilo, priced by {@link WeightPricing}. */
    private static SaleItem priced(SaleItemType type, String name, BigDecimal unitPrice, BigDecimal rate, int quantity,
                                   boolean soldByWeight) {
        BigDecimal subtotal = WeightPricing.amount(unitPrice, quantity, soldByWeight);
        BigDecimal taxRate = rate != null ? rate : BigDecimal.ZERO;
        SaleItem saleItem = new SaleItem();
        saleItem.setSoldByWeight(soldByWeight);
        saleItem.setItemType(type);
        saleItem.setItemName(name);
        saleItem.setQuantity(quantity);
        saleItem.setUnits(quantity);
        saleItem.setUnitPrice(unitPrice);
        saleItem.setSubtotal(subtotal);
        saleItem.setTaxRate(taxRate);
        saleItem.setTaxAmount(taxIncluded(subtotal, taxRate));
        return saleItem;
    }

    /** The two parts of a split sale, or none for a normal one. */
    private static List<SalePaymentCommand> splitPayments(CreateSaleCommand command) {
        List<SalePaymentCommand> parts = command.payments();
        if (parts == null || parts.isEmpty()) {
            return List.of();
        }
        if (parts.size() < 2 || parts.size() > MAX_PAYMENT_PARTS || parts.stream().anyMatch(p -> p == null
                || p.paymentMethod() == null || p.paymentMethod().isBlank() || p.amount() == null || p.amount().signum() <= 0)) {
            throw new IllegalArgumentException("Una venta mixta lleva entre dos y " + MAX_PAYMENT_PARTS
                    + " pagos, cada uno con su medio y un valor mayor a cero");
        }
        List<String> methods = parts.stream().map(p -> normalizePaymentMethod(p.paymentMethod())).toList();
        if (methods.stream().distinct().count() != methods.size()) {
            throw new IllegalArgumentException("Cada pago debe usar un medio distinto");
        }
        if (methods.contains(CREDIT_PAYMENT_METHOD) || methods.contains(MIXED_PAYMENT_METHOD)) {
            throw new IllegalArgumentException("El fiado no se puede combinar con otro medio de pago");
        }
        return parts;
    }

    private static BigDecimal cashPart(List<SalePaymentCommand> split) {
        return split.stream().filter(p -> CASH_PAYMENT_METHOD.equals(normalizePaymentMethod(p.paymentMethod())))
                .map(SalePaymentCommand::amount).findFirst().orElse(BigDecimal.ZERO);
    }

    /** The requested discount, within what the caller may give: a seller up to the store's percentage. */
    private BigDecimal discountFor(CreateSaleCommand command, BigDecimal gross) {
        BigDecimal discount = command.discountAmount();
        if (discount == null || discount.signum() == 0) {
            return BigDecimal.ZERO;
        }
        discount = discount.setScale(2, java.math.RoundingMode.HALF_UP);
        if (discount.signum() < 0 || discount.compareTo(gross) >= 0) {
            throw new IllegalArgumentException("El descuento debe ser mayor a cero y menor que el total de la venta");
        }
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_SELLER"))) {
            BigDecimal percent = settingsFacade.getPosSettings().maxSellerDiscountPercent();
            BigDecimal limit = gross.multiply(percent).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
            if (discount.compareTo(limit) > 0) {
                throw new IllegalArgumentException("Tu descuento máximo es " + percent.stripTrailingZeros().toPlainString()
                        + "% (" + limit + "). Pide a un administrador o supervisor que haga la venta.");
            }
        }
        return discount;
    }

    /** Amount of the store promotion the ticket asks for (zero without one); the POS never sends the amount. */
    private BigDecimal promotionFor(CreateSaleCommand command) {
        return command.promotionId() == null ? BigDecimal.ZERO
                : promotionFacade.amountForSale(command.promotionId()).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    /**
     * Whole discount a resent ticket asks for: the manual part plus its promotion's amount today. Null when the
     * promotion can no longer be applied, so the resend counts as another ticket.
     */
    private BigDecimal requestedDiscount(CreateSaleCommand command) {
        BigDecimal manual = command.discountAmount() == null ? BigDecimal.ZERO : command.discountAmount();
        try {
            return manual.add(promotionFor(command));
        } catch (IllegalArgumentException | EntityNotFoundException e) {
            return null;
        }
    }

    /** Shares the ticket discount among the lines by their value; the running total keeps the cents exact. */
    private static void spreadDiscount(List<SaleItem> items, BigDecimal gross, BigDecimal discount) {
        BigDecimal seen = BigDecimal.ZERO;
        BigDecimal given = BigDecimal.ZERO;
        for (SaleItem item : items) {
            seen = seen.add(item.getSubtotal());
            BigDecimal upToHere = discount.multiply(seen).divide(gross, 2, java.math.RoundingMode.HALF_UP);
            BigDecimal share = upToHere.subtract(given);
            given = upToHere;
            item.setDiscountAmount(share);
            item.setSubtotal(item.getSubtotal().subtract(share));
            item.setTaxAmount(taxIncluded(item.getSubtotal(), item.getTaxRate()));
        }
    }

    private static BigDecimal taxIncluded(BigDecimal subtotal, BigDecimal taxRate) {
        BigDecimal taxFactor = BigDecimal.ONE.add(taxRate.divide(BigDecimal.valueOf(100), 4, java.math.RoundingMode.HALF_UP));
        return subtotal.subtract(subtotal.divide(taxFactor, 2, java.math.RoundingMode.HALF_UP));
    }

    /** Whether the request is the same ticket as the recorded sale: lines, payment method and the chosen customer. */
    private static boolean sameTicket(Sale sale, CreateSaleCommand command, BigDecimal discount) {
        boolean split = command.payments() != null && !command.payments().isEmpty();
        if (command.items() == null || discount == null
                || sale.getDiscountAmount().compareTo(discount) != 0
                || !sale.getPaymentMethod().equals(split ? MIXED_PAYMENT_METHOD : normalizePaymentMethod(command.paymentMethod()))
                || (split && !sameParts(sale, command.payments()))
                || (command.customerId() != null && !command.customerId().equals(sale.getCustomerId()))) {
            return false;
        }
        List<String> recorded = sale.getItems().stream()
                .map(i -> i.getProductId() + "/" + i.getServiceId() + "/" + i.getPresentationId() + "/" + i.getComboId()
                        + "/" + i.getProductPromotionId() + "x" + i.getQuantity())
                .sorted().toList();
        List<String> requested = command.items().stream()
                .map(i -> i.productId() + "/" + i.serviceId() + "/" + i.presentationId() + "/" + i.comboId()
                        + "/" + i.productPromotionId() + "x" + i.quantity())
                .sorted().toList();
        return recorded.equals(requested);
    }

    private static boolean sameParts(Sale sale, List<SalePaymentCommand> requested) {
        return sale.getPayments().stream()
                .map(p -> p.getPaymentMethod() + p.getAmount().stripTrailingZeros().toPlainString()).sorted().toList()
                .equals(requested.stream()
                        .map(p -> normalizePaymentMethod(p.paymentMethod()) + p.amount().stripTrailingZeros().toPlainString())
                        .sorted().toList());
    }

    private static String normalizePaymentMethod(String paymentMethod) {
        return (paymentMethod == null || paymentMethod.isBlank()) ? "CASH" : paymentMethod.trim().toUpperCase();
    }

    private static String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null) {
            return null;
        }
        String trimmed = idempotencyKey.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    @Override
    public Page<SaleDto> searchSales(
            Long customerId,
            LocalDateTime dateFrom,
            LocalDateTime dateTo,
            Pageable pageable
    ) {
        return saleRepository.searchSales(requireCurrentStoreId(), restrictedSellerId().orElse(null), customerId, dateFrom, dateTo, pageable)
                .map(saleMapper::toDto);
    }

    @Override
    @Transactional
    public SaleReturnDto registerReturn(Long saleId, CreateSaleReturnCommand command) {
        Long storeId = requireCurrentStoreId();
        Sale sale = saleRepository.findForUpdate(saleId, storeId)
                .filter(this::isVisibleToCurrentUser)
                .orElseThrow(() -> new EntityNotFoundException("Venta no encontrada con ID: " + saleId));
        if (sale.getVoidedAt() != null) {
            throw new IllegalArgumentException("No se puede devolver una venta anulada");
        }

        if (command.items() == null || command.items().isEmpty()) {
            throw new IllegalArgumentException("La devolución debe contener al menos un ítem");
        }

        var auth = SecurityContextHolder.getContext().getAuthentication();
        String username = (auth != null) ? auth.getName() : "admin";
        Long userId = userFacade.findByUsername(username)
                .map(u -> u.id())
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario autenticado"));

        productFacade.lockStock(sale.getItems().stream()
                .flatMap(item -> java.util.stream.Stream.concat(java.util.stream.Stream.ofNullable(item.getProductId()),
                        item.getComponents().stream().map(SaleItemComponent::getProductId)))
                .toList());

        SaleReturn saleReturn = new SaleReturn();
        saleReturn.setSaleId(saleId);
        saleReturn.setStoreId(storeId);
        saleReturn.setUserId(userId);
        saleReturn.setReason(command.reason() != null ? command.reason().trim() : null);

        BigDecimal totalRefund = BigDecimal.ZERO;
        List<SaleReturnItem> items = new ArrayList<>();

        for (CreateSaleReturnItemCommand itemCommand : command.items()) {
            if (itemCommand.saleItemId() == null) {
                throw new IllegalArgumentException("El ID de la línea de venta es obligatorio");
            }
            if (itemCommand.quantity() <= 0) {
                throw new IllegalArgumentException("La cantidad a devolver debe ser mayor a cero");
            }

            SaleItem saleItem = saleItemRepository.findById(itemCommand.saleItemId())
                    .orElseThrow(() -> new EntityNotFoundException("Ítem de venta no encontrado con ID: " + itemCommand.saleItemId()));

            if (!saleItem.getSale().getId().equals(saleId)) {
                throw new IllegalArgumentException("El ítem " + itemCommand.saleItemId() + " no pertenece a la venta " + saleId);
            }

            int alreadyReturned = saleReturnRepository.sumReturnedQuantityBySaleItemId(itemCommand.saleItemId());
            int returnable = saleItem.getQuantity() - alreadyReturned;
            if (itemCommand.quantity() > returnable) {
                throw new IllegalArgumentException("No se puede devolver más de lo disponible para el ítem "
                        + itemCommand.saleItemId() + " (disponible para devolver: " + returnable + ")");
            }

            // Repone el stock: una devolución de CLIENTE incrementa inventario (distinto de
            // "RETURN"/"DEVOLUCION", que en este módulo significa devolución al proveedor).
            // Un servicio no tiene stock: su devolución solo reembolsa.
            // La línea se devuelve en la presentación en que se vendió y repone sus unidades sueltas.
            int unitsPerLineQuantity = saleItem.getQuantity() > 0 ? saleItem.getUnits() / saleItem.getQuantity() : 1;
            int unitsBack = itemCommand.quantity() * unitsPerLineQuantity;
            if (saleItem.getItemType() == SaleItemType.PRODUCT) {
                inventoryFacade.registerMovement(saleItem.getProductId(), "DEVOLUCION_VENTA", unitsBack,
                        "Devolución de venta Factura: " + sale.getInvoiceNumber());
            } else if (saleItem.getItemType() == SaleItemType.COMBO) {
                // Combos completos (RN-COMBO-006): cada uno repone lo que movió al venderse, según la copia de la línea.
                for (SaleItemComponent component : saleItem.getComponents()) {
                    int componentUnitsBack = itemCommand.quantity() * (component.getUnits() / saleItem.getQuantity());
                    inventoryFacade.registerMovement(component.getProductId(), "DEVOLUCION_VENTA", componentUnitsBack,
                            "Devolución de venta Factura: " + sale.getInvoiceNumber() + " (combo " + saleItem.getItemName() + ")");
                }
            }

            // Lo cobrado por esas unidades (con su descuento), acumulado para que devolverlo todo sume la línea exacta.
            BigDecimal subtotal = chargedFor(saleItem, alreadyReturned + itemCommand.quantity())
                    .subtract(chargedFor(saleItem, alreadyReturned));
            totalRefund = totalRefund.add(subtotal);

            SaleReturnItem returnItem = new SaleReturnItem();
            returnItem.setSaleReturn(saleReturn);
            returnItem.setSaleItemId(itemCommand.saleItemId());
            returnItem.setProductId(saleItem.getProductId());
            returnItem.setServiceId(saleItem.getServiceId());
            returnItem.setQuantity(itemCommand.quantity());
            returnItem.setUnits(unitsBack);
            returnItem.setUnitPrice(subtotal.divide(BigDecimal.valueOf(itemCommand.quantity()), 2, java.math.RoundingMode.HALF_UP));
            returnItem.setSubtotal(subtotal);
            items.add(returnItem);
        }

        saleReturn.setTotalRefund(totalRefund);
        saleReturn.setItems(items);

        BigDecimal cashRefund = BigDecimal.ZERO;
        if (CREDIT_PAYMENT_METHOD.equals(sale.getPaymentMethod())) {
            // Venta a fiado: la devolución baja la deuda en lugar de devolver dinero (RN-SALE-006); lo que el
            // cliente ya había pagado de esa parte se le devuelve en dinero.
            BigDecimal applied = creditFacade.registerReturn(sale.getCustomerId(), saleId, totalRefund);
            cashRefund = totalRefund.subtract(applied == null ? BigDecimal.ZERO : applied);
        } else if (CASH_PAYMENT_METHOD.equals(sale.getPaymentMethod())) {
            cashRefund = totalRefund;
        } else if (MIXED_PAYMENT_METHOD.equals(sale.getPaymentMethod())) {
            // Lo pagado en efectivo se devuelve primero en efectivo; el resto sale por el otro medio.
            BigDecimal paidInCash = sale.getPayments().stream()
                    .filter(p -> CASH_PAYMENT_METHOD.equals(p.getPaymentMethod()))
                    .map(SalePayment::getAmount).findFirst().orElse(BigDecimal.ZERO);
            cashRefund = totalRefund.min(paidInCash.subtract(saleReturnRepository.sumCashRefundBySaleId(saleId, storeId)));
        }
        saleReturn.setCashRefund(cashRefund);
        if (cashRefund.signum() > 0) {
            // The cash leaves the drawer of whoever processes the return, never the one of the original sale.
            cashRegisterFacade.attachToOpenSession(userId).ifPresent(saleReturn::setCashSessionId);
        }

        SaleReturn saved = saleReturnRepository.save(saleReturn);
        return saleReturnMapper.toDto(saved, sale.getInvoiceNumber());
    }

    private static BigDecimal chargedFor(SaleItem item, int quantity) {
        return item.getSubtotal().multiply(BigDecimal.valueOf(quantity))
                .divide(BigDecimal.valueOf(item.getQuantity()), 2, java.math.RoundingMode.HALF_UP);
    }

    @Override
    public List<SaleReturnDto> getReturnsBySale(Long saleId) {
        Long storeId = requireCurrentStoreId();
        Sale sale = saleRepository.findById(saleId)
                .filter(s -> s.getStoreId().equals(storeId))
                .filter(this::isVisibleToCurrentUser)
                .orElseThrow(() -> new EntityNotFoundException("Venta no encontrada con ID: " + saleId));

        return saleReturnRepository.findAllBySaleIdOrderByCreatedAtDesc(saleId).stream()
                .map(r -> saleReturnMapper.toDto(r, sale.getInvoiceNumber()))
                .toList();
    }

    @Override
    @Transactional
    public void lockForInvoicing(Long storeId, Long saleId) {
        if (saleRepository.findForUpdate(saleId, storeId).filter(s -> s.getVoidedAt() != null).isPresent()) {
            throw new IllegalArgumentException("No se puede facturar la venta " + saleId + ": está anulada");
        }
    }

    /** Un SELLER solo ve las ventas que él registró (RN-SALE-005); los demás roles ven las de todo el local. */
    @Override
    public Optional<Long> restrictedSellerId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getAuthorities().stream().noneMatch(a -> "ROLE_SELLER".equals(a.getAuthority()))) {
            return Optional.empty();
        }
        return Optional.of(userFacade.findByUsername(auth.getName())
                .map(u -> u.id())
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario autenticado")));
    }

    private boolean isVisibleToCurrentUser(Sale sale) {
        return restrictedSellerId().map(userId -> userId.equals(sale.getUserId())).orElse(true);
    }

    private static Long requireCurrentStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
