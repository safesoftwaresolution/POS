package com.sciencebot.pos.sales.internal.services;

import com.sciencebot.pos.combos.ComboFacade;
import com.sciencebot.pos.promotions.PromotionFacade;
import com.sciencebot.pos.services.ServiceFacade;
import com.sciencebot.pos.products.WeightPricing;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.audit.AuditAction;
import com.sciencebot.pos.audit.AuditFacade;
import com.sciencebot.pos.audit.FieldChange;
import com.sciencebot.pos.cashregister.CashRegisterFacade;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.credit.CreditFacade;
import com.sciencebot.pos.customers.CustomerDto;
import com.sciencebot.pos.customers.CustomerFacade;
import com.sciencebot.pos.inventory.InventoryFacade;
import com.sciencebot.pos.sales.*;
import com.sciencebot.pos.sales.internal.entities.Sale;
import com.sciencebot.pos.sales.internal.entities.SaleCorrectionRequest;
import com.sciencebot.pos.sales.internal.entities.SaleItem;
import com.sciencebot.pos.sales.internal.mappers.SaleCorrectionMapper;
import com.sciencebot.pos.sales.internal.repositories.SaleCorrectionRequestRepository;
import com.sciencebot.pos.sales.internal.repositories.SaleRepository;
import com.sciencebot.pos.sales.internal.repositories.SaleReturnRepository;
import com.sciencebot.pos.settings.SettingsFacade;
import com.sciencebot.pos.users.UserFacade;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@Transactional(readOnly = true)
public class SaleCorrectionServiceImpl implements SaleCorrectionFacade {

    private static final String CREDIT = "CREDIT";
    private static final String MIXED = "MIXED";
    private static final String GENERAL_CUSTOMER_IDENTIFICATION = "9999999999";
    private static final String AUDIT_ENTITY = "Sale";

    private final SaleRepository saleRepository;
    private final SaleReturnRepository saleReturnRepository;
    private final SaleCorrectionRequestRepository requests;
    private final SaleCorrectionMapper mapper;
    private final CustomerFacade customerFacade;
    private final CreditFacade creditFacade;
    private final InventoryFacade inventoryFacade;
    private final CashRegisterFacade cashRegisterFacade;
    private final UserFacade userFacade;
    private final AuditFacade auditFacade;
    private final List<SaleCorrectionGuard> guards;
    private final SettingsFacade settingsFacade;
    private final ProductFacade productFacade;
    private final SaleLineBuilder saleLines;
    private final ServiceFacade serviceFacade;
    private final ComboFacade comboFacade;
    private final PromotionFacade promotionFacade;

    public SaleCorrectionServiceImpl(SaleRepository saleRepository, SaleReturnRepository saleReturnRepository,
                                     SaleCorrectionRequestRepository requests, SaleCorrectionMapper mapper,
                                     @Lazy CustomerFacade customerFacade, @Lazy CreditFacade creditFacade,
                                     @Lazy InventoryFacade inventoryFacade, @Lazy CashRegisterFacade cashRegisterFacade,
                                     @Lazy UserFacade userFacade, @Lazy AuditFacade auditFacade,
                                     List<SaleCorrectionGuard> guards, @Lazy SettingsFacade settingsFacade,
                                     @Lazy ProductFacade productFacade, SaleLineBuilder saleLines,
                                     @Lazy ServiceFacade serviceFacade, @Lazy ComboFacade comboFacade,
                                     @Lazy PromotionFacade promotionFacade) {
        this.saleLines = saleLines;
        this.serviceFacade = serviceFacade;
        this.comboFacade = comboFacade;
        this.promotionFacade = promotionFacade;
        this.productFacade = productFacade;
        this.saleRepository = saleRepository;
        this.saleReturnRepository = saleReturnRepository;
        this.requests = requests;
        this.mapper = mapper;
        this.customerFacade = customerFacade;
        this.creditFacade = creditFacade;
        this.inventoryFacade = inventoryFacade;
        this.cashRegisterFacade = cashRegisterFacade;
        this.userFacade = userFacade;
        this.auditFacade = auditFacade;
        this.guards = guards;
        this.settingsFacade = settingsFacade;
    }

    @Override
    @Transactional
    public SaleCorrectionDto request(Long saleId, RequestSaleCorrectionCommand command) {
        Long storeId = requireStoreId();
        Actor actor = currentActor();
        Sale sale = lockSale(saleId, storeId);
        if (actor.seller() && !sale.getUserId().equals(actor.userId())) {
            throw new EntityNotFoundException("Venta no encontrada con ID: " + saleId);
        }
        assertCorrectable(sale);
        requireOpenSession(sale);
        if (requests.existsByStoreIdAndPendingSaleId(storeId, saleId)) {
            throw new IllegalArgumentException("Esta venta ya tiene una solicitud pendiente");
        }

        SaleCorrectionRequest request = new SaleCorrectionRequest();
        request.setStoreId(storeId);
        request.setSaleId(saleId);
        request.setPendingSaleId(saleId);
        request.setType(command.type());
        if (command.type() == SaleCorrectionType.PAYMENT_METHOD) {
            request.setRequestedPaymentMethod(requireNewMethod(sale, command.paymentMethod()));
        } else if (command.type() == SaleCorrectionType.CUSTOMER) {
            request.setRequestedCustomerId(requireNewCustomer(sale, command.customerId()).id());
        } else if (command.type() == SaleCorrectionType.ITEMS) {
            request.setRequestedItems(mapper.writeLines(describe(sale, requireNewLines(sale, command.items()))));
        }
        request.setReason(command.reason().trim());
        request.setRequestedBy(actor.userId());
        request.setRequestedAt(LocalDateTime.now());
        return mapper.toDto(requests.save(request), sale);
    }

    @Override
    public Page<SaleCorrectionDto> list(SaleCorrectionStatus status, Pageable pageable) {
        Long storeId = requireStoreId();
        Page<SaleCorrectionRequest> page = status == null
                ? requests.findByStoreIdOrderByRequestedAtDescIdDesc(storeId, pageable)
                : requests.findByStoreIdAndStatusOrderByRequestedAtDescIdDesc(storeId, status, pageable);
        return page.map(r -> mapper.toDto(r, saleRepository.findById(r.getSaleId()).orElseThrow()));
    }

    @Override
    @Transactional
    public SaleCorrectionDto approve(Long id, ReviewSaleCorrectionCommand command) {
        Long storeId = requireStoreId();
        Actor actor = currentActor();
        SaleCorrectionRequest request = requireRequest(id, storeId);
        // The sale's row lock serialises two reviews of the same request and a return arriving at the same time.
        Sale sale = lockSale(request.getSaleId(), storeId);
        // A rejected request may be reviewed again, as long as nobody is waiting on another one for the sale.
        SaleCorrectionStatus previous = requests.findStatus(id, storeId);
        if (previous == SaleCorrectionStatus.APPROVED) {
            throw new IllegalArgumentException("La solicitud ya fue aprobada");
        }
        if (previous == SaleCorrectionStatus.REJECTED) {
            if (requests.existsByStoreIdAndPendingSaleId(storeId, sale.getId())) {
                throw new IllegalArgumentException("Esta venta tiene otra solicitud pendiente: revisa primero esa");
            }
            auditFacade.record(AUDIT_ENTITY, sale.getId(), AuditAction.UPDATE, actor.userId(), actor.username(),
                    Map.of("correction", new FieldChange(request.getReviewNote() == null ? "REJECTED"
                            : "REJECTED: " + request.getReviewNote(), "APPROVED")));
        }
        assertCorrectable(sale);

        switch (request.getType()) {
            case VOID -> voidSale(sale, actor);
            case PAYMENT_METHOD -> {
                String method = command.paymentMethod() == null || command.paymentMethod().isBlank()
                        ? request.getRequestedPaymentMethod() : command.paymentMethod();
                request.setRequestedPaymentMethod(requireNewMethod(sale, method));
                changePaymentMethod(sale, request.getRequestedPaymentMethod(), actor);
            }
            case CUSTOMER -> {
                Long customerId = command.customerId() == null ? request.getRequestedCustomerId() : command.customerId();
                CustomerDto customer = requireNewCustomer(sale, customerId);
                request.setRequestedCustomerId(customer.id());
                changeCustomer(sale, customer, actor);
            }
            case ITEMS -> {
                List<CreateSaleItemCommand> lines = command.items() != null && !command.items().isEmpty()
                        ? command.items()
                        : mapper.readLines(request.getRequestedItems()).stream().map(SaleCorrectionServiceImpl::toCommand).toList();
                requireNewLines(sale, lines);
                request.setRequestedItems(mapper.writeLines(describe(sale, lines)));
                changeItems(sale, lines, actor);
            }
        }
        // Last, because it locks the cash session: a sale also locks its products first and the session after, so
        // taking them in another order deadlocks. A closed session rolls everything above back.
        requireOpenSession(sale);
        return close(request, sale, SaleCorrectionStatus.APPROVED, actor, command.note());
    }

    @Override
    @Transactional
    public SaleCorrectionDto reject(Long id, ReviewSaleCorrectionCommand command) {
        Long storeId = requireStoreId();
        SaleCorrectionRequest request = requireRequest(id, storeId);
        Sale sale = lockSale(request.getSaleId(), storeId);
        requirePending(id, storeId);
        return close(request, sale, SaleCorrectionStatus.REJECTED, currentActor(), command.note());
    }

    private void voidSale(Sale sale, Actor actor) {
        // Products before the customer's debt, as a sale does: see ProductFacade.lockStock.
        productFacade.lockStock(sale.getItems().stream()
                .flatMap(item -> java.util.stream.Stream.concat(java.util.stream.Stream.ofNullable(item.getProductId()),
                        item.getComponents().stream().map(component -> component.getProductId())))
                .toList());
        if (CREDIT.equals(sale.getPaymentMethod())) {
            reverseCharge(sale);
        }
        for (SaleItem item : sale.getItems()) {
            if (item.getItemType() == SaleItemType.PRODUCT) {
                restock(item.getProductId(), item.getUnits(), sale);
            }
            // A combo line moved the products it was made of when it was sold.
            item.getComponents().forEach(component -> restock(component.getProductId(), component.getUnits(), sale));
        }
        sale.setVoidedAt(LocalDateTime.now());
        sale.setVoidedBy(actor.userId());
        auditFacade.record(AUDIT_ENTITY, sale.getId(), AuditAction.DELETE, actor.userId(), actor.username(), Map.of());
    }

    private void restock(Long productId, int units, Sale sale) {
        inventoryFacade.registerMovement(productId, "DEVOLUCION_VENTA", units,
                "Anulación de venta Factura: " + sale.getInvoiceNumber());
    }

    private void changePaymentMethod(Sale sale, String method, Actor actor) {
        String previous = sale.getPaymentMethod();
        if (CREDIT.equals(previous)) {
            reverseCharge(sale);
        }
        // The parts go away with the change, so the audit entry keeps what each one was: "MIXED (CASH 500, NEQUI 700)".
        String before = sale.getPayments().isEmpty() ? previous : previous + " (" + sale.getPayments().stream()
                .map(p -> p.getPaymentMethod() + " " + p.getAmount().stripTrailingZeros().toPlainString())
                .collect(java.util.stream.Collectors.joining(", ")) + ")";
        sale.getPayments().clear();
        sale.setPaymentMethod(method);
        sale.setCashReceived(CREDIT.equals(method) ? BigDecimal.ZERO : sale.getTotalAmount());
        sale.setCashChange(BigDecimal.ZERO);
        if (CREDIT.equals(method)) {
            chargeAsSeller(sale, sale.getCustomerId(), null);
        }
        auditFacade.record(AUDIT_ENTITY, sale.getId(), AuditAction.UPDATE, actor.userId(), actor.username(),
                Map.of("paymentMethod", new FieldChange(before, method)));
    }

    private void changeCustomer(Sale sale, CustomerDto customer, Actor actor) {
        Long previous = sale.getCustomerId();
        if (CREDIT.equals(sale.getPaymentMethod())) {
            LocalDate due = creditFacade.findChargeDueDate(sale.getStoreId(), sale.getId()).orElse(null);
            // Both accounts in one order, so two opposite changes wait for each other: see CreditFacade.lockAccounts.
            creditFacade.lockAccounts(List.of(previous, customer.id()));
            reverseCharge(sale);
            chargeAsSeller(sale, customer.id(), due);
        }
        sale.setCustomerId(customer.id());
        auditFacade.record(AUDIT_ENTITY, sale.getId(), AuditAction.UPDATE, actor.userId(), actor.username(),
                Map.of("customerId", new FieldChange(previous, customer.id())));
    }

    /** What makes two lines the same thing sold at the same price. */
    private record LineKey(Long productId, Long presentationId, Long serviceId, Long comboId, Long productPromotionId) {
        static LineKey of(SaleItem i) {
            return new LineKey(i.getProductId(), i.getPresentationId(), i.getServiceId(), i.getComboId(),
                    i.getProductPromotionId());
        }

        static LineKey of(CreateSaleItemCommand c) {
            return new LineKey(c.productId(), c.presentationId(), c.serviceId(), c.comboId(), c.productPromotionId());
        }
    }

    private List<CreateSaleItemCommand> requireNewLines(Sale sale, List<CreateSaleItemCommand> lines) {
        if (MIXED.equals(sale.getPaymentMethod())) {
            throw new IllegalArgumentException("No se pueden cambiar los productos de una venta con pago mixto: "
                    + "anúlala y regístrala de nuevo");
        }
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("Deja al menos un producto; para quitar todo, elimina la venta");
        }
        for (CreateSaleItemCommand line : lines) {
            long targets = java.util.stream.Stream.of(line.productId(), line.serviceId(), line.comboId())
                    .filter(Objects::nonNull).count();
            if (targets != 1 || line.quantity() <= 0) {
                throw new IllegalArgumentException("Cada línea necesita un producto, servicio o combo y una cantidad");
            }
        }
        // A line sold as part of a group keeps its price, so it can only move by whole groups.
        for (SaleItem item : sale.getItems()) {
            Integer group = item.getPromotionQuantity();
            if (group != null && lines.stream().anyMatch(l -> LineKey.of(l).equals(LineKey.of(item))
                    && l.quantity() % group != 0)) {
                throw new IllegalArgumentException("La promoción " + item.getPromotionName() + " aplica por grupos de "
                        + group + " unidades iguales");
            }
        }
        if (lines.stream().map(LineKey::of).distinct().count() != lines.size()) {
            throw new IllegalArgumentException("Hay líneas repetidas: súmalas en una sola");
        }
        Map<LineKey, Integer> sold = sale.getItems().stream().collect(java.util.stream.Collectors.toMap(
                LineKey::of, SaleItem::getQuantity, Integer::sum));
        if (sold.equals(lines.stream().collect(java.util.stream.Collectors.toMap(
                LineKey::of, CreateSaleItemCommand::quantity)))) {
            throw new IllegalArgumentException("La venta ya tiene esos productos");
        }
        return lines;
    }

    /** The requested lines with the name and price the reviewer will see: the sold ones keep theirs. */
    private List<SaleCorrectionLineDto> describe(Sale sale, List<CreateSaleItemCommand> lines) {
        Map<LineKey, SaleItem> sold = sale.getItems().stream()
                .collect(java.util.stream.Collectors.toMap(LineKey::of, i -> i, (a, b) -> a));
        return lines.stream().map(line -> {
            SaleItem kept = sold.get(LineKey.of(line));
            if (kept != null) {
                SaleCorrectionLineDto dto = mapper.toLine(kept);
                return new SaleCorrectionLineDto(dto.productId(), dto.presentationId(), dto.serviceId(), dto.comboId(),
                        dto.productPromotionId(), dto.name(), line.quantity(), dto.unitPrice(), dto.soldByWeight());
            }
            return describeNew(line);
        }).toList();
    }

    private SaleCorrectionLineDto describeNew(CreateSaleItemCommand line) {
        String name;
        BigDecimal price;
        boolean soldByWeight = false;
        if (line.serviceId() != null) {
            var service = serviceFacade.getById(line.serviceId())
                    .orElseThrow(() -> new EntityNotFoundException("Servicio no encontrado con ID: " + line.serviceId()));
            name = service.name();
            price = service.price();
        } else if (line.comboId() != null) {
            var combo = comboFacade.getById(line.comboId())
                    .orElseThrow(() -> new EntityNotFoundException("Combo no encontrado con ID: " + line.comboId()));
            name = combo.name();
            price = combo.salePrice();
        } else {
            var product = productFacade.getById(line.productId())
                    .orElseThrow(() -> new EntityNotFoundException("Producto no encontrado con ID: " + line.productId()));
            name = product.name();
            price = product.salePrice();
            soldByWeight = product.soldByWeight();
            if (line.presentationId() != null) {
                var presentation = productFacade.findActivePresentation(line.productId(), line.presentationId())
                        .orElseThrow(() -> new IllegalArgumentException("La presentación no existe o está inactiva"));
                name = name + " — " + presentation.name();
                price = presentation.salePrice();
            }
            if (line.productPromotionId() != null) {
                price = promotionFacade.priceForSale(line.productPromotionId(), line.productId(), line.presentationId())
                        .price();
            }
        }
        return new SaleCorrectionLineDto(line.productId(), line.presentationId(), line.serviceId(), line.comboId(),
                line.productPromotionId(), name, line.quantity(), price, soldByWeight);
    }

    private static CreateSaleItemCommand toCommand(SaleCorrectionLineDto l) {
        return new CreateSaleItemCommand(l.productId(), l.serviceId(), l.quantity(), l.presentationId(), l.comboId(),
                l.productPromotionId());
    }

    /**
     * Leaves the sale with the requested lines. Lines already sold keep their price, added ones take today's, the
     * ticket discount is spread again and only the difference in units moves stock.
     */
    private void changeItems(Sale sale, List<CreateSaleItemCommand> lines, Actor actor) {
        List<Long> productIds = new java.util.ArrayList<>();
        sale.getItems().forEach(item -> {
            productIds.add(item.getProductId());
            item.getComponents().forEach(c -> productIds.add(c.getProductId()));
        });
        lines.forEach(line -> {
            productIds.add(line.productId());
            if (line.comboId() != null) {
                comboFacade.getById(line.comboId())
                        .ifPresent(combo -> combo.components().forEach(c -> productIds.add(c.productId())));
            }
        });
        if (sale.getVoucherName() != null && lines.stream().anyMatch(l -> l.productPromotionId() != null)) {
            throw new IllegalArgumentException("El bono no se combina con descuentos ni promociones");
        }
        productFacade.lockStock(productIds.stream().filter(Objects::nonNull).toList());

        LocalDate due = null;
        if (CREDIT.equals(sale.getPaymentMethod())) {
            due = creditFacade.findChargeDueDate(sale.getStoreId(), sale.getId()).orElse(null);
            // Before the total changes: what comes off the debt is what was charged.
            reverseCharge(sale);
        }
        String before = summary(sale);
        BigDecimal previousTotal = sale.getTotalAmount();

        Map<LineKey, SaleItem> wanted = new java.util.HashMap<>();
        Map<LineKey, CreateSaleItemCommand> requested = lines.stream()
                .collect(java.util.stream.Collectors.toMap(LineKey::of, l -> l));
        Map<Long, Integer> toSell = new java.util.TreeMap<>();
        // Everything that goes back to stock first, so what the new lines need is there.
        for (SaleItem item : List.copyOf(sale.getItems())) {
            CreateSaleItemCommand line = requested.get(LineKey.of(item));
            boolean keep = line != null && !wanted.containsKey(LineKey.of(item));
            int quantity = keep ? line.quantity() : 0;
            if (keep && item.isSoldByWeight()) {
                WeightPricing.requireValidWeight(quantity);
            }
            if (item.getItemType() == SaleItemType.PRODUCT) {
                int units = rescale(item.getUnits(), item.getQuantity(), quantity);
                move(item.getProductId(), units - item.getUnits(), sale, toSell);
                item.setUnits(units);
            }
            for (var component : item.getComponents()) {
                int units = rescale(component.getUnits(), item.getQuantity(), quantity);
                move(component.getProductId(), units - component.getUnits(), sale, toSell);
                component.setUnits(units);
            }
            if (keep) {
                if (item.getItemType() == SaleItemType.COMBO) {
                    item.setUnits(quantity);
                }
                item.setQuantity(quantity);
                wanted.put(LineKey.of(item), item);
            } else {
                sale.getItems().remove(item);
            }
        }
        toSell.forEach((productId, units) -> inventoryFacade.registerMovement(productId, "VENTA", units,
                "Corrección de venta Factura: " + sale.getInvoiceNumber()));
        for (CreateSaleItemCommand line : lines) {
            if (!wanted.containsKey(LineKey.of(line))) {
                SaleItem added = saleLines.build(line, sale.getInvoiceNumber(), false);
                added.setSale(sale);
                sale.getItems().add(added);
            }
        }

        reprice(sale);
        sale.setCashReceived(CREDIT.equals(sale.getPaymentMethod()) ? BigDecimal.ZERO : sale.getTotalAmount());
        sale.setCashChange(BigDecimal.ZERO);
        if (CREDIT.equals(sale.getPaymentMethod())) {
            chargeAsSeller(sale, sale.getCustomerId(), due);
        }
        auditFacade.record(AUDIT_ENTITY, sale.getId(), AuditAction.UPDATE, actor.userId(), actor.username(),
                Map.of("items", new FieldChange(before, summary(sale)),
                        "totalAmount", new FieldChange(previousTotal, sale.getTotalAmount())));
    }

    private static int rescale(int units, int quantity, int newQuantity) {
        try {
            return Math.toIntExact((long) units / quantity * newQuantity);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("La cantidad es demasiado grande");
        }
    }

    /** Puts back now; what has to leave is collected and sold after everything else is back. */
    private void move(Long productId, int delta, Sale sale, Map<Long, Integer> toSell) {
        if (delta < 0) {
            inventoryFacade.registerMovement(productId, "DEVOLUCION_VENTA", -delta,
                    "Corrección de venta Factura: " + sale.getInvoiceNumber());
        } else if (delta > 0) {
            toSell.merge(productId, delta, Integer::sum);
        }
    }

    private static void reprice(Sale sale) {
        BigDecimal total = BigDecimal.ZERO;
        for (SaleItem item : sale.getItems()) {
            BigDecimal gross = WeightPricing.amount(item.getUnitPrice(), item.getQuantity(), item.isSoldByWeight());
            item.setDiscountAmount(BigDecimal.ZERO);
            item.setSubtotal(gross);
            item.setTaxAmount(SaleLineBuilder.taxIncluded(gross, item.getTaxRate()));
            total = total.add(gross);
        }
        if (sale.getVoucherMinPurchase() != null && total.compareTo(sale.getVoucherMinPurchase()) < 0) {
            throw new IllegalArgumentException("El nuevo total no alcanza la compra mínima del bono: elimina la venta y regístrala de nuevo");
        }
        BigDecimal discount = sale.getDiscountAmount();
        if (discount.signum() > 0) {
            if (discount.compareTo(total) >= 0) {
                throw new IllegalArgumentException("El descuento de la venta (" + discount.stripTrailingZeros().toPlainString()
                        + ") es mayor que el nuevo total: elimina la venta y regístrala de nuevo");
            }
            SaleServiceImpl.spreadDiscount(sale.getItems(), total, discount);
            total = total.subtract(discount);
        }
        sale.setTotalAmount(total);
    }

    private static String summary(Sale sale) {
        return sale.getItems().stream().map(i -> i.getQuantity() + " x " + i.getItemName())
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private void chargeAsSeller(Sale sale, Long customerId, LocalDate due) {
        creditFacade.registerChargeFor(customerId, sale.getId(), sale.getTotalAmount(), due, sale.getUserId(),
                userFacade.findUsernameById(sale.getUserId()).orElse(null));
    }

    /** Takes the whole sale off the customer's debt; if part of it was already paid, nothing changes. */
    private void reverseCharge(Sale sale) {
        BigDecimal applied = creditFacade.registerReturn(sale.getCustomerId(), sale.getId(), sale.getTotalAmount());
        if (applied == null || applied.compareTo(sale.getTotalAmount()) < 0) {
            throw new IllegalArgumentException("El cliente ya abonó parte de este fiado: no se puede corregir la venta");
        }
    }

    /** The sale can still change: not voided, no returns and no documents elsewhere. */
    private void assertCorrectable(Sale sale) {
        if (sale.getVoidedAt() != null) {
            throw new IllegalArgumentException("La venta ya está anulada");
        }
        if (saleReturnRepository.existsByStoreIdAndSaleId(sale.getStoreId(), sale.getId())) {
            throw new IllegalArgumentException("La venta tiene devoluciones y no se puede corregir");
        }
        guards.forEach(g -> g.assertCorrectable(sale.getStoreId(), sale.getId()));
    }

    /** Takes the session's row lock, so the cash cannot be closed until this transaction ends. */
    private void requireOpenSession(Sale sale) {
        if (sale.getCashSessionId() == null || !cashRegisterFacade.lockIfOpen(sale.getCashSessionId())) {
            throw new IllegalArgumentException("Solo se pueden corregir ventas de una caja que siga abierta");
        }
    }

    private String requireNewMethod(Sale sale, String method) {
        if (method == null || method.isBlank()) {
            throw new IllegalArgumentException("Elige el nuevo método de pago");
        }
        String value = method.trim().toUpperCase();
        if (MIXED.equals(value)) {
            throw new IllegalArgumentException("No se puede cambiar a pago mixto: anula la venta y regístrala de nuevo");
        }
        if (settingsFacade.getActiveValuesByTopic("PAYMENT_METHODS").stream().noneMatch(v -> v.code().equals(value))) {
            throw new IllegalArgumentException("Ese método de pago no existe");
        }
        if (value.equals(sale.getPaymentMethod())) {
            throw new IllegalArgumentException("La venta ya tiene ese método de pago");
        }
        if (CREDIT.equals(value) && customerFacade.getById(sale.getCustomerId())
                .map(c -> GENERAL_CUSTOMER_IDENTIFICATION.equals(c.identification())).orElse(true)) {
            throw new IllegalArgumentException("No se puede fiar al Cliente General: cambia primero el cliente");
        }
        return value;
    }

    private CustomerDto requireNewCustomer(Sale sale, Long customerId) {
        if (customerId == null) {
            throw new IllegalArgumentException("Elige el nuevo cliente");
        }
        CustomerDto customer = customerFacade.getById(customerId)
                .orElseThrow(() -> new EntityNotFoundException("Cliente no encontrado con ID: " + customerId));
        if (!customer.active()) {
            throw new IllegalArgumentException("El cliente está inactivo");
        }
        if (Objects.equals(customer.id(), sale.getCustomerId())) {
            throw new IllegalArgumentException("La venta ya es de ese cliente");
        }
        if (CREDIT.equals(sale.getPaymentMethod()) && GENERAL_CUSTOMER_IDENTIFICATION.equals(customer.identification())) {
            throw new IllegalArgumentException("No se puede fiar al Cliente General: elige un cliente registrado");
        }
        return customer;
    }

    private Sale lockSale(Long saleId, Long storeId) {
        return saleRepository.findForUpdate(saleId, storeId)
                .orElseThrow(() -> new EntityNotFoundException("Venta no encontrada con ID: " + saleId));
    }

    private SaleCorrectionRequest requireRequest(Long id, Long storeId) {
        return requests.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new EntityNotFoundException("Solicitud no encontrada con ID: " + id));
    }

    private void requirePending(Long id, Long storeId) {
        if (requests.findStatus(id, storeId) != SaleCorrectionStatus.PENDING) {
            throw new IllegalArgumentException("La solicitud ya fue revisada");
        }
    }

    private SaleCorrectionDto close(SaleCorrectionRequest request, Sale sale, SaleCorrectionStatus status, Actor actor,
                                    String note) {
        request.setStatus(status);
        request.setPendingSaleId(null);
        request.setReviewedBy(actor.userId());
        request.setReviewedAt(LocalDateTime.now());
        request.setReviewNote(note == null || note.isBlank() ? null : note.trim());
        return mapper.toDto(requests.save(request), sale);
    }

    private record Actor(Long userId, String username, boolean seller) {
    }

    private Actor currentActor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            throw new IllegalStateException("No se pudo identificar al usuario autenticado");
        }
        Long userId = userFacade.findByUsername(auth.getName()).map(u -> u.id())
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario autenticado"));
        boolean seller = auth.getAuthorities().stream().anyMatch(a -> "ROLE_SELLER".equals(a.getAuthority()));
        return new Actor(userId, auth.getName(), seller);
    }

    private static Long requireStoreId() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
