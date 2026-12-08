package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.purchaseimports.PurchaseInvoiceAuditDto;
import com.sciencebot.pos.purchaseimports.PurchaseInvoiceAuditFacade;
import com.sciencebot.pos.purchaseimports.internal.entities.InvoiceEvidencePhoto;
import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseInvoiceAudit;
import com.sciencebot.pos.purchaseimports.internal.repositories.PurchaseInvoiceAuditRepository;
import com.sciencebot.pos.storage.PrivateStorageFacade;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.stream.IntStream;

/** Reads the evidence of the current store. The database is read first; storage is called without a transaction. */
@Service
class PurchaseInvoiceAuditService implements PurchaseInvoiceAuditFacade {

    private final PurchaseInvoiceAuditRepository audits;
    private final PrivateStorageFacade storage;
    private final com.sciencebot.pos.purchases.PurchaseFacade purchases;
    private final TransactionTemplate transaction;

    PurchaseInvoiceAuditService(PurchaseInvoiceAuditRepository audits, PrivateStorageFacade storage,
            com.sciencebot.pos.purchases.PurchaseFacade purchases, PlatformTransactionManager transactionManager) {
        this.purchases = purchases;
        this.audits = audits;
        this.storage = storage;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setReadOnly(true);
    }

    @Override
    public org.springframework.data.domain.Page<Summary> list(org.springframework.data.domain.Pageable pageable) {
        Long storeId = requireStore();
        return transaction.execute(status -> audits.findByStoreIdOrderByIdDesc(storeId, pageable).map(audit -> {
            var purchase = purchases.getById(audit.getPurchaseId()).orElseThrow();
            return new Summary(audit.getPurchaseId(), purchase.supplierName(), purchase.invoiceNumber(),
                    purchase.totalAmount(), audit.getConfirmedBy(), audit.getConfirmedAt());
        }));
    }

    @Override
    public PurchaseInvoiceAuditDto getByPurchase(Long purchaseId) {
        return transaction.execute(status -> {
            PurchaseInvoiceAudit audit = require(purchaseId);
            var photos = IntStream.range(0, audit.getPhotos().size())
                    .mapToObj(position -> {
                        InvoiceEvidencePhoto photo = audit.getPhotos().get(position);
                        return new PurchaseInvoiceAuditDto.Photo(position, photo.getSha256(),
                                photo.getContentType(), photo.getSizeBytes());
                    })
                    .toList();
            return new PurchaseInvoiceAuditDto(audit.getPurchaseId(), audit.getConfirmedBy(),
                    audit.getConfirmedAt(), audit.isCostIncludesTax(), audit.getReadingJson(),
                    audit.getConfirmedJson(), photos);
        });
    }

    @Override
    public PhotoContent loadPhoto(Long purchaseId, int position) {
        InvoiceEvidencePhoto photo = transaction.execute(status -> {
            var photos = require(purchaseId).getPhotos();
            if (position < 0 || position >= photos.size()) {
                throw new EntityNotFoundException("Foto no encontrada");
            }
            return photos.get(position);
        });
        byte[] content = storage.load(photo.getStorageKey());
        if (!InvoicePhotos.sha256(content).equals(photo.getSha256())) {
            throw new IllegalStateException("La foto guardada no coincide con la huella registrada");
        }
        return new PhotoContent(content, photo.getContentType());
    }

    private static Long requireStore() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }

    private PurchaseInvoiceAudit require(Long purchaseId) {
        return audits.findByStoreIdAndPurchaseId(requireStore(), purchaseId)
                .orElseThrow(() -> new EntityNotFoundException("La compra no tiene fotos de factura"));
    }
}
