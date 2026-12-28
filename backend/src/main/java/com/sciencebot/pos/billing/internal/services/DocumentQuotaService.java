package com.sciencebot.pos.billing.internal.services;

import com.sciencebot.pos.billing.dto.DocumentQuotaDto;
import com.sciencebot.pos.billing.dto.DocumentQuotaGrantDto;
import com.sciencebot.pos.billing.internal.entities.BillingDocumentQuota;
import com.sciencebot.pos.billing.internal.entities.BillingDocumentQuotaGrant;
import com.sciencebot.pos.billing.internal.entities.ElectronicInvoice;
import com.sciencebot.pos.billing.internal.repositories.BillingDocumentQuotaGrantRepository;
import com.sciencebot.pos.billing.internal.repositories.BillingDocumentQuotaRepository;
import com.sciencebot.pos.billing.internal.repositories.ElectronicInvoiceRepository;
import com.sciencebot.pos.stores.PlanDto;
import com.sciencebot.pos.stores.PlanStoreResolver;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Yearly electronic-invoice quota of a plan (V75). A pool is the plan store (the business main store, or the store
 * itself) and every store of its business shares it. The quota year starts when the pool's invoicing first becomes
 * ACTIVE and renews every 12 months. Only production invoices count; a rejected one gives its unit back.
 * Allowance: a plan without electronic invoicing gets 0, a plan with invoicing and no number of documents has no
 * limit, any other plan gets its documents per year; the platform can grant extra documents for the current year.
 */
@Service
public class DocumentQuotaService {

    private static final Logger log = LoggerFactory.getLogger(DocumentQuotaService.class);

    /** What a reservation may do with its invoice: emit it, or leave it blocked with {@code message}. */
    public record Decision(boolean allowed, String message) {
        static final Decision ALLOWED = new Decision(true, null);
    }

    private record Pool(Long planStoreId, Set<Long> storeIds, PlanDto plan) {}

    private record Allowance(boolean unlimited, int included) {}

    private final BillingDocumentQuotaRepository quotas;
    private final BillingDocumentQuotaGrantRepository grants;
    private final ElectronicInvoiceRepository invoices;
    private final StoreFacade stores;
    private final PlanStoreResolver planStores;

    public DocumentQuotaService(BillingDocumentQuotaRepository quotas, BillingDocumentQuotaGrantRepository grants,
                                ElectronicInvoiceRepository invoices,
                                @Lazy StoreFacade stores, @Lazy PlanStoreResolver planStores) {
        this.quotas = quotas;
        this.grants = grants;
        this.invoices = invoices;
        this.stores = stores;
        this.planStores = planStores;
    }

    /**
     * Inside the reservation of an invoice: takes a unit of the quota when the invoice needs one. With a limit, the
     * pool row is locked first, so two invoices of the same pool never both take the last document.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Decision tryConsume(ElectronicInvoice invoice, LocalDateTime now) {
        if (!invoice.needsQuota()) {
            return Decision.ALLOWED;
        }
        Pool pool = poolOf(invoice.getStoreId());
        Allowance allowance = allowanceOf(pool.plan());
        if (allowance.unlimited()) {
            invoice.countAgainstQuota(now);
            return Decision.ALLOWED;
        }
        BillingDocumentQuota quota = lockPool(pool.planStoreId(), now);
        LocalDateTime start = quota.periodStart(now);
        long limit = allowance.included() + grants.sumDocuments(pool.planStoreId(), start);
        long used = invoices.countQuotaUsage(pool.storeIds(), start, start.plusYears(1));
        if (used >= limit) {
            log.info("Quota used up for plan store {}: {} of {} documents, invoice of sale {} not sent",
                    pool.planStoreId(), used, limit, invoice.getSaleId());
            boolean notIncluded = limit == 0 && (pool.plan() == null || !pool.plan().billingIncluded());
            return new Decision(false, notIncluded ? NOT_INCLUDED_MESSAGE
                    : exhaustedMessage(used, limit, start.plusYears(1)));
        }
        // `now` was read before waiting for the lock, so the pool may have been anchored after it by an invoice that
        // started later. A unit stamped before the anchor belongs to no quota year and would never be counted.
        invoice.countAgainstQuota(now.isBefore(quota.getPeriodAnchor()) ? quota.getPeriodAnchor() : now);
        return Decision.ALLOWED;
    }

    /** Starts the quota year of the store's pool, unless it already started. Called when invoicing becomes ACTIVE. */
    @Transactional
    public void startQuotaYear(Long storeId, LocalDateTime now) {
        quotas.insertIfMissing(planStores.planStoreId(storeId), now);
    }

    @Transactional(readOnly = true)
    public DocumentQuotaDto status(Long storeId) {
        Objects.requireNonNull(storeId, "El ID del local es obligatorio");
        Pool pool = poolOf(storeId);
        return statusOf(pool, quotas.findById(pool.planStoreId()), LocalDateTime.now());
    }

    /** The SUPER_ADMIN grants extra documents to the store's pool for the current quota year. */
    @Transactional
    public DocumentQuotaDto grant(Long storeId, int documents, String reason, String actor) {
        Objects.requireNonNull(storeId, "El ID del local es obligatorio");
        if (documents < 1 || documents > 100_000) {
            throw new IllegalArgumentException("La cantidad de documentos debe estar entre 1 y 100000");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("El motivo es obligatorio");
        }
        String trimmedReason = reason.trim();
        if (trimmedReason.length() > 255) {
            throw new IllegalArgumentException("El motivo no puede superar los 255 caracteres");
        }
        Pool pool = poolOf(storeId);
        if (allowanceOf(pool.plan()).unlimited()) {
            throw new IllegalStateException("El plan del local no tiene límite de documentos: no hace falta asignar más");
        }
        BillingDocumentQuota quota = quotas.findByIdForUpdate(pool.planStoreId()).orElseThrow(() ->
                new IllegalStateException("La facturación electrónica del local aún no se ha activado: el año del "
                        + "cupo empieza al activarla"));
        LocalDateTime now = LocalDateTime.now();
        grants.save(BillingDocumentQuotaGrant.of(pool.planStoreId(), quota.periodStart(now), documents,
                trimmedReason, actor));
        return statusOf(pool, Optional.of(quota), now);
    }

    private DocumentQuotaDto statusOf(Pool pool, Optional<BillingDocumentQuota> quota, LocalDateTime now) {
        Allowance allowance = allowanceOf(pool.plan());
        String planCode = pool.plan() != null ? pool.plan().code() : null;
        boolean billingIncluded = pool.plan() != null && pool.plan().billingIncluded();
        Integer included = allowance.unlimited() ? null : allowance.included();
        if (quota.isEmpty()) {
            return new DocumentQuotaDto(pool.planStoreId(), planCode, billingIncluded, allowance.unlimited(), included,
                    0, 0, included, null, null, List.of());
        }
        LocalDateTime start = quota.get().periodStart(now);
        LocalDateTime end = start.plusYears(1);
        List<DocumentQuotaGrantDto> granted = grants
                .findByPlanStoreIdAndPeriodStartOrderByIdAsc(pool.planStoreId(), start).stream()
                .map(g -> new DocumentQuotaGrantDto(g.getId(), g.getDocuments(), g.getReason(), g.getGrantedBy(),
                        g.getCreatedAt()))
                .toList();
        int extra = granted.stream().mapToInt(DocumentQuotaGrantDto::documents).sum();
        int used = Math.toIntExact(invoices.countQuotaUsage(pool.storeIds(), start, end));
        Integer remaining = allowance.unlimited() ? null : Math.max(0, allowance.included() + extra - used);
        return new DocumentQuotaDto(pool.planStoreId(), planCode, billingIncluded, allowance.unlimited(), included,
                extra, used, remaining, start, end, granted);
    }

    /**
     * Locks the pool row, creating it first when a store invoices without one (anchored at {@code now}: activation
     * normally creates it, and V75 created the pools that were already active).
     */
    private BillingDocumentQuota lockPool(Long planStoreId, LocalDateTime now) {
        Optional<BillingDocumentQuota> locked = quotas.findByIdForUpdate(planStoreId);
        if (locked.isPresent()) {
            return locked.get();
        }
        quotas.insertIfMissing(planStoreId, now);
        return quotas.findByIdForUpdate(planStoreId).orElseThrow(() ->
                new IllegalStateException("No se pudo iniciar el cupo de documentos del local " + planStoreId));
    }

    private Pool poolOf(Long storeId) {
        Long planStoreId = planStores.planStoreId(storeId);
        if (planStoreId == null) {
            throw new IllegalStateException("No se pudo resolver el plan del local " + storeId);
        }
        Set<Long> storeIds = new LinkedHashSet<>();
        storeIds.add(planStoreId);
        Long businessId = stores.getBusinessId(planStoreId);
        if (businessId != null) {
            stores.listByBusiness(businessId).stream().map(StoreDto::id).filter(Objects::nonNull).forEach(storeIds::add);
        }
        return new Pool(planStoreId, storeIds, planOf(planStoreId));
    }

    private PlanDto planOf(Long planStoreId) {
        String planCode = stores.getById(planStoreId).planCode();
        if (planCode == null) {
            return null;
        }
        return stores.listPlans().stream().filter(p -> planCode.equalsIgnoreCase(p.code())).findFirst().orElse(null);
    }

    /** No plan (or no invoicing in it) = 0; invoicing without a number of documents = no limit. */
    private static Allowance allowanceOf(PlanDto plan) {
        if (plan == null || !plan.billingIncluded()) {
            return new Allowance(false, 0);
        }
        Integer documents = plan.includedDocumentsPerYear();
        return documents == null ? new Allowance(true, 0) : new Allowance(false, documents);
    }

    private static final String NOT_INCLUDED_MESSAGE = "El plan del local no incluye facturación electrónica. "
            + "Cambia de plan o pide documentos a la plataforma y vuelve a intentar la factura.";

    static String exhaustedMessage(long used, long limit, LocalDateTime renewsAt) {
        return "Se agotaron los documentos electrónicos del plan para este año (" + used + " de " + limit
                + " usados; el cupo se renueva el " + renewsAt.toLocalDate() + "). Pide más documentos a la "
                + "plataforma y vuelve a intentar la factura.";
    }
}
