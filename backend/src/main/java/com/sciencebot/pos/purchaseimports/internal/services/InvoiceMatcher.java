package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.products.ProductDto;
import com.sciencebot.pos.products.ProductFacade;
import com.sciencebot.pos.purchaseimports.InvoiceMatchDto;
import com.sciencebot.pos.purchaseimports.MatchInvoiceCommand;
import com.sciencebot.pos.purchaseimports.internal.entities.PurchaseLineAlias;
import com.sciencebot.pos.purchaseimports.internal.repositories.PurchaseLineAliasRepository;
import com.sciencebot.pos.purchases.PurchaseDto;
import com.sciencebot.pos.purchases.PurchaseFacade;
import com.sciencebot.pos.suppliers.SupplierDto;
import com.sciencebot.pos.suppliers.SupplierFacade;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Suggests the supplier and the product of each line. Only a remembered match or an exact, unique name is
 * preselected: a wrong product would corrupt stock and cost, so anything similar is left to the person.
 */
@Service
@ConditionalOnProperty(name = "purchase-imports.enabled", havingValue = "true")
@Transactional(readOnly = true)
class InvoiceMatcher {
    private static final int MAX_CANDIDATES = 3;
    private static final int MIN_TAX_ID_DIGITS = 6;

    private final SupplierFacade suppliers;
    private final ProductFacade products;
    private final PurchaseFacade purchases;
    private final PurchaseLineAliasRepository aliases;

    InvoiceMatcher(SupplierFacade suppliers, ProductFacade products, PurchaseFacade purchases,
            PurchaseLineAliasRepository aliases) {
        this.suppliers = suppliers;
        this.products = products;
        this.purchases = purchases;
        this.aliases = aliases;
    }

    InvoiceMatchDto match(MatchInvoiceCommand command) {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new IllegalStateException("No hay un local activo en el contexto de la solicitud");
        }
        List<String> descriptions = command.descriptions() == null ? List.of() : command.descriptions();
        if (descriptions.size() > DraftNormalizer.MAX_LINES) {
            throw new IllegalArgumentException("Una factura admite hasta " + DraftNormalizer.MAX_LINES + " líneas");
        }
        Long supplierId = supplierId(command);
        List<ProductDto> catalog = descriptions.isEmpty() ? List.of()
                : products.searchProducts(null, null, true, Pageable.unpaged()).getContent();
        Map<String, PurchaseLineAlias> remembered = remembered(storeId, supplierId, descriptions);
        List<InvoiceMatchDto.Line> lines = descriptions.stream()
                .map(description -> line(TextKey.of(description), remembered, catalog))
                .toList();
        return new InvoiceMatchDto(supplierId, duplicate(supplierId, command.invoiceNumber()), lines);
    }

    private Long supplierId(MatchInvoiceCommand command) {
        if (command.supplierId() != null) {
            return suppliers.getById(command.supplierId())
                    .orElseThrow(() -> new EntityNotFoundException(
                            "Proveedor no encontrado con ID: " + command.supplierId()))
                    .id();
        }
        List<SupplierDto> active = allSuppliers().stream().filter(SupplierDto::active).toList();
        String taxId = digits(command.supplierTaxId());
        Long byTaxId = only(active, supplier -> sameTaxId(taxId, digits(supplier.taxId())));
        if (byTaxId != null) {
            return byTaxId;
        }
        String name = TextKey.of(command.supplierName());
        return name.isEmpty() ? null : only(active, supplier -> name.equals(TextKey.of(supplier.companyName())));
    }

    /** A supplier of the store, active or not, that already has this tax id or this name. */
    Optional<SupplierDto> alreadyRegistered(String companyName, String taxId) {
        String wantedDigits = digits(taxId);
        String wantedName = TextKey.of(companyName);
        return allSuppliers().stream()
                .filter(supplier -> sameTaxId(wantedDigits, digits(supplier.taxId()))
                        || wantedName.equals(TextKey.of(supplier.companyName())))
                .findFirst();
    }

    private List<SupplierDto> allSuppliers() {
        return suppliers.searchSuppliers(null, Pageable.unpaged()).getContent();
    }

    private static Long only(List<SupplierDto> list, java.util.function.Predicate<SupplierDto> test) {
        List<SupplierDto> found = list.stream().filter(test).limit(2).toList();
        return found.size() == 1 ? found.getFirst().id() : null;
    }

    private static String digits(String taxId) {
        return taxId == null ? "" : taxId.replaceAll("\\D", "");
    }

    /** Tolerates that only one of the two carries the check digit. */
    private static boolean sameTaxId(String a, String b) {
        if (a.length() < MIN_TAX_ID_DIGITS || b.length() < MIN_TAX_ID_DIGITS) {
            return false;
        }
        String shorter = a.length() <= b.length() ? a : b;
        String longer = shorter == a ? b : a;
        return longer.startsWith(shorter) && longer.length() - shorter.length() <= 1;
    }

    private Map<String, PurchaseLineAlias> remembered(Long storeId, Long supplierId, List<String> descriptions) {
        if (supplierId == null || descriptions.isEmpty()) {
            return Map.of();
        }
        Set<String> keys = descriptions.stream().map(TextKey::of).collect(Collectors.toSet());
        return aliases.findByStoreIdAndSupplierIdAndDescriptionKeyIn(storeId, supplierId, keys).stream()
                .collect(Collectors.toMap(PurchaseLineAlias::getDescriptionKey, Function.identity()));
    }

    private static InvoiceMatchDto.Line line(String key, Map<String, PurchaseLineAlias> remembered,
            List<ProductDto> catalog) {
        PurchaseLineAlias alias = remembered.get(key);
        if (alias != null && catalog.stream().anyMatch(product -> product.id().equals(alias.getProductId()))) {
            return new InvoiceMatchDto.Line(alias.getProductId(), InvoiceMatchDto.Source.REMEMBERED,
                    alias.getUnitsPerPackage(), List.of());
        }
        List<ProductDto> exact = catalog.stream().filter(product -> key.equals(TextKey.of(product.name()))).toList();
        if (exact.size() == 1) {
            return new InvoiceMatchDto.Line(exact.getFirst().id(), InvoiceMatchDto.Source.EXACT_NAME, 1, List.of());
        }
        return new InvoiceMatchDto.Line(null, null, 1, candidates(key, catalog));
    }

    private static List<InvoiceMatchDto.Candidate> candidates(String key, List<ProductDto> catalog) {
        Set<String> words = words(key);
        return catalog.stream()
                .map(product -> Map.entry(product, similarity(words, words(TextKey.of(product.name())))))
                .filter(scored -> scored.getValue() > 0)
                .sorted(Map.Entry.<ProductDto, Double>comparingByValue(Comparator.reverseOrder()))
                .limit(MAX_CANDIDATES)
                .map(scored -> new InvoiceMatchDto.Candidate(scored.getKey().id(), scored.getKey().name()))
                .toList();
    }

    private static Set<String> words(String key) {
        return Arrays.stream(key.split(" ")).filter(word -> !word.isEmpty()).collect(Collectors.toSet());
    }

    /** Share of the product's words found in the line; below half it is not worth suggesting. */
    private static double similarity(Set<String> line, Set<String> product) {
        long common = product.stream().filter(line::contains).count();
        double share = product.isEmpty() ? 0 : (double) common / product.size();
        return share >= 0.5 ? share : 0;
    }

    private Long duplicate(Long supplierId, String invoiceNumber) {
        if (supplierId == null || invoiceNumber == null || invoiceNumber.isBlank()) {
            return null;
        }
        return purchases.findBySupplierInvoice(supplierId, invoiceNumber).map(PurchaseDto::id).orElse(null);
    }
}
