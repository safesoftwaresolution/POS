package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.purchaseimports.InvoiceDraftDto;
import com.sciencebot.pos.purchaseimports.InvoiceMatchDto;
import com.sciencebot.pos.purchaseimports.MatchInvoiceCommand;
import com.sciencebot.pos.purchaseimports.InvoicePhoto;
import com.sciencebot.pos.purchaseimports.PurchaseImportFacade;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

/** Reading is deliberately not transactional: it calls an external provider and writes nothing. */
@Service
@ConditionalOnProperty(name = "purchase-imports.enabled", havingValue = "true")
class PurchaseImportServiceImpl implements PurchaseImportFacade {

    private final InvoiceReader reader;
    private final InvoiceMatcher matcher;

    PurchaseImportServiceImpl(InvoiceReader reader, InvoiceMatcher matcher) {
        this.reader = reader;
        this.matcher = matcher;
    }

    @Override
    public InvoiceMatchDto match(MatchInvoiceCommand command) {
        return matcher.match(command);
    }

    @Override
    public InvoiceDraftDto read(List<InvoicePhoto> photos) {
        if (TenantContext.getStoreId() == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        List<InvoiceReader.Photo> valid = InvoicePhotos.validate(photos);
        int batchSize = reader.maxPhotosPerRequest();
        var parts = new ArrayList<JsonNode>();
        for (int from = 0; from < valid.size(); from += batchSize) {
            parts.add(reader.read(valid.subList(from, Math.min(from + batchSize, valid.size()))));
        }
        return DraftNormalizer.normalize(parts,
                valid.stream().map(photo -> InvoicePhotos.sha256(photo.content())).toList());
    }
}
