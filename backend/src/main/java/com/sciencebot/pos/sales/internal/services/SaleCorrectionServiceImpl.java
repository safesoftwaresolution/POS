package com.sciencebot.pos.sales.internal.services;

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

    public SaleCorrectionServiceImpl(SaleRepository saleRepository, SaleReturnRepository saleReturnRepository,
                                     SaleCorrectionRequestRepository requests, SaleCorrectionMapper mapper,
                                     @Lazy CustomerFacade customerFacade, @Lazy CreditFacade creditFacade,
                                     @Lazy InventoryFacade inventoryFacade, @Lazy CashRegisterFacade cashRegisterFacade,
                                     @Lazy UserFacade userFacade, @Lazy AuditFacade auditFacade,
                                     List<SaleCorrectionGuard> guards, @Lazy SettingsFacade settingsFacade,
                                     @Lazy ProductFacade productFacade) {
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
        requirePending(id, storeId);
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
