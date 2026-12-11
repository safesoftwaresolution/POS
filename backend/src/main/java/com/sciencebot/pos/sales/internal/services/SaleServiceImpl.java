package com.sciencebot.pos.sales.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.sales.*;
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
import com.sciencebot.pos.credit.CreditFacade;
import com.sciencebot.pos.customers.CreateCustomerCommand;
import com.sciencebot.pos.customers.CustomerFacade;
import com.sciencebot.pos.customers.CustomerDto;
import com.sciencebot.pos.products.PresentationDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.products.ProductDto;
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
            org.springframework.context.ApplicationEventPublisher eventPublisher
    ) {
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
                if (!sameTicket(existing.get(), command)) {
                    throw new SaleAlreadyRegisteredException(existing.get().getInvoiceNumber());
                }
                return saleMapper.toDto(existing.get());
            }
        }

        if (command.items() == null || command.items().isEmpty()) {
            throw new IllegalArgumentException("La venta debe contener al menos un producto");
        }
        // Una venta a fiado no recibe dinero: el total pasa a ser deuda del cliente (RN-SALE-006).
        final String paymentMethod = normalizePaymentMethod(command.paymentMethod());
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

        for (CreateSaleItemCommand itemCommand : command.items()) {
            if ((itemCommand.productId() == null) == (itemCommand.serviceId() == null)) {
                throw new IllegalArgumentException("Cada ítem debe indicar un producto o un servicio (solo uno de los dos)");
            }
            if (itemCommand.quantity() <= 0) {
                throw new IllegalArgumentException("La cantidad debe ser mayor a cero");
            }

            SaleItem saleItem = itemCommand.serviceId() != null
                    ? buildServiceItem(itemCommand)
                    : buildProductItem(itemCommand, invoiceNumber);
            saleItem.setSale(sale);
            total = total.add(saleItem.getSubtotal());
            items.add(saleItem);
        }

        // The cashier charges what the screen shows: if prices moved in between, nothing is recorded (rolls back stock).
        if (command.totalAmount() != null && command.totalAmount().setScale(2, java.math.RoundingMode.HALF_UP)
                .compareTo(total.setScale(2, java.math.RoundingMode.HALF_UP)) != 0) {
            throw new SalePriceChangedException(total);
        }

        if (!onCredit && command.cashReceived().compareTo(total) < 0) {
            throw new IllegalArgumentException("El efectivo recibido (" + command.cashReceived() + ") es insuficiente para cubrir el total (" + total + ")");
        }

        sale.setTotalAmount(total);
        sale.setCashChange(onCredit ? BigDecimal.ZERO : command.cashReceived().subtract(total));
        sale.setItems(items);
        sale.setIdempotencyKey(key);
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
            throw new IllegalArgumentException("Stock insuficiente para el producto: " + product.name() + " (Disponible: " + product.quantityAvailable() + " unidades)");
        }

        // Register movement in Inventory module (descuenta stock internamente, siempre en unidades sueltas)
        inventoryFacade.registerMovement(itemCommand.productId(), "VENTA", units, "Venta registrada Factura: " + invoiceNumber);

        BigDecimal unitPrice = presentation == null ? product.salePrice() : presentation.salePrice();
        String itemName = presentation == null ? product.name() : product.name() + " — " + presentation.name();
        SaleItem saleItem = priced(SaleItemType.PRODUCT, itemName, unitPrice, product.taxRate(), itemCommand.quantity());
        saleItem.setProductId(itemCommand.productId());
        saleItem.setUnits(units);
        if (presentation != null) {
            saleItem.setPresentationId(presentation.id());
            saleItem.setPresentationName(presentation.name());
            saleItem.setUnitMeasureCode(presentation.unitMeasureCode());
        }
        return saleItem;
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

    /** Precio con IVA incluido: el impuesto se desglosa del subtotal. */
    private static SaleItem priced(SaleItemType type, String name, BigDecimal unitPrice, BigDecimal rate, int quantity) {
        BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(quantity));
        BigDecimal taxRate = rate != null ? rate : BigDecimal.ZERO;
        BigDecimal taxFactor = BigDecimal.ONE.add(taxRate.divide(BigDecimal.valueOf(100), 4, java.math.RoundingMode.HALF_UP));
        BigDecimal netSubtotal = subtotal.divide(taxFactor, 2, java.math.RoundingMode.HALF_UP);

        SaleItem saleItem = new SaleItem();
        saleItem.setItemType(type);
        saleItem.setItemName(name);
        saleItem.setQuantity(quantity);
        saleItem.setUnits(quantity);
        saleItem.setUnitPrice(unitPrice);
        saleItem.setSubtotal(subtotal);
        saleItem.setTaxRate(taxRate);
        saleItem.setTaxAmount(subtotal.subtract(netSubtotal));
        return saleItem;
    }

    /** Whether the request is the same ticket as the recorded sale: lines, payment method and the chosen customer. */
    private static boolean sameTicket(Sale sale, CreateSaleCommand command) {
        if (command.items() == null
                || !sale.getPaymentMethod().equals(normalizePaymentMethod(command.paymentMethod()))
                || (command.customerId() != null && !command.customerId().equals(sale.getCustomerId()))) {
            return false;
        }
        List<String> recorded = sale.getItems().stream()
                .map(i -> i.getProductId() + "/" + i.getServiceId() + "/" + i.getPresentationId() + "x" + i.getQuantity())
                .sorted().toList();
        List<String> requested = command.items().stream()
                .map(i -> i.productId() + "/" + i.serviceId() + "/" + i.presentationId() + "x" + i.quantity())
                .sorted().toList();
        return recorded.equals(requested);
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
        Sale sale = saleRepository.findById(saleId)
                .filter(s -> s.getStoreId().equals(storeId))
                .filter(this::isVisibleToCurrentUser)
                .orElseThrow(() -> new EntityNotFoundException("Venta no encontrada con ID: " + saleId));

        if (command.items() == null || command.items().isEmpty()) {
            throw new IllegalArgumentException("La devolución debe contener al menos un ítem");
        }

        var auth = SecurityContextHolder.getContext().getAuthentication();
        String username = (auth != null) ? auth.getName() : "admin";
        Long userId = userFacade.findByUsername(username)
                .map(u -> u.id())
                .orElseThrow(() -> new IllegalStateException("No se pudo identificar al usuario autenticado"));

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
            }

            BigDecimal subtotal = saleItem.getUnitPrice().multiply(BigDecimal.valueOf(itemCommand.quantity()));
            totalRefund = totalRefund.add(subtotal);

            SaleReturnItem returnItem = new SaleReturnItem();
            returnItem.setSaleReturn(saleReturn);
            returnItem.setSaleItemId(itemCommand.saleItemId());
            returnItem.setProductId(saleItem.getProductId());
            returnItem.setServiceId(saleItem.getServiceId());
            returnItem.setQuantity(itemCommand.quantity());
            returnItem.setUnits(unitsBack);
            returnItem.setUnitPrice(saleItem.getUnitPrice());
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
        } else if ("CASH".equals(sale.getPaymentMethod())) {
            cashRefund = totalRefund;
        }
        saleReturn.setCashRefund(cashRefund);
        if (cashRefund.signum() > 0) {
            // The cash leaves the drawer of whoever processes the return, never the one of the original sale.
            cashRegisterFacade.attachToOpenSession(userId).ifPresent(saleReturn::setCashSessionId);
        }

        SaleReturn saved = saleReturnRepository.save(saleReturn);
        return saleReturnMapper.toDto(saved, sale.getInvoiceNumber());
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
