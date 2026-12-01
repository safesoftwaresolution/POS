package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.purchaseimports.InvoiceDraftDto;
import com.sciencebot.pos.purchaseimports.InvoiceReadingDisabledException;
import com.sciencebot.pos.purchaseimports.ConfirmInvoiceCommand;
import com.sciencebot.pos.purchaseimports.InvoiceCostsCommand;
import com.sciencebot.pos.purchaseimports.InvoiceCostsDto;
import com.sciencebot.pos.purchaseimports.PurchaseImportSettingsDto;
import com.sciencebot.pos.purchases.PurchaseDto;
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

    private final ReadingTokens tokens;
    private final ImportSettings settings;
    private final InvoiceConfirmationService confirmations;

    PurchaseImportServiceImpl(InvoiceReader reader, InvoiceMatcher matcher, ReadingTokens tokens,
            ImportSettings settings, InvoiceConfirmationService confirmations) {
        this.tokens = tokens;
        this.settings = settings;
        this.confirmations = confirmations;
        this.reader = reader;
        this.matcher = matcher;
    }

    @Override
    public InvoiceMatchDto match(MatchInvoiceCommand command) {
        requireEnabledStore();
        return matcher.match(command);
    }

    @Override
    public InvoiceCostsDto previewCosts(InvoiceCostsCommand command) {
        boolean costIncludesTax = settings.costIncludesTax(requireEnabledStore());
        return new InvoiceCostsDto(costIncludesTax, confirmations.unitCosts(command, costIncludesTax));
    }

    @Override
    public PurchaseDto confirm(ConfirmInvoiceCommand command, List<InvoicePhoto> photos, String idempotencyKey) {
        return confirmations.confirm(requireEnabledStore(), command, photos, idempotencyKey);
    }

    @Override
    public PurchaseImportSettingsDto getSettings() {
        return new PurchaseImportSettingsDto(settings.costIncludesTax(requireEnabledStore()));
    }

    @Override
    public PurchaseImportSettingsDto saveSettings(PurchaseImportSettingsDto update) {
        settings.save(requireEnabledStore(), update.costIncludesTax());
        return update;
    }

    @Override
    public InvoiceDraftDto read(List<InvoicePhoto> photos) {
        Long storeId = requireEnabledStore();
        List<InvoiceReader.Photo> valid = InvoicePhotos.validate(photos);
        int batchSize = reader.maxPhotosPerRequest();
        var parts = new ArrayList<JsonNode>();
        for (int from = 0; from < valid.size(); from += batchSize) {
            parts.add(reader.read(valid.subList(from, Math.min(from + batchSize, valid.size()))));
        }
        InvoiceDraftDto draft = DraftNormalizer.normalize(parts,
                valid.stream().map(photo -> InvoicePhotos.sha256(photo.content())).toList());
        return draft.withReadingToken(tokens.sign(storeId, draft));
    }

    /** The server switch is not enough: the platform administrator activates each store. */
    private Long requireEnabledStore() {
        Long storeId = requireStore();
        if (!settings.readingEnabled(storeId)) {
            throw new InvoiceReadingDisabledException();
        }
        return storeId;
    }

    private static Long requireStore() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        return storeId;
    }
}
