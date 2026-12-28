package com.sciencebot.pos.stores;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;

/**
 * Replaces ALL the editable content of a plan (the code and the sort order never change). A null price or null
 * documents clears the value ("not defined yet"); a null or empty {@code extraPacks} removes every pack.
 * A plan with electronic invoicing must say how many documents it includes: null would mean no limit.
 */
public record UpdatePlanCommand(
    @NotBlank(message = "El nombre del plan es obligatorio")
    @Size(max = 50, message = "El nombre del plan admite hasta 50 caracteres")
    String name,
    @NotNull(message = "El límite de usuarios adicionales es obligatorio")
    @Min(value = 0, message = "El límite de usuarios adicionales debe estar entre 0 y 1000")
    @Max(value = 1000, message = "El límite de usuarios adicionales debe estar entre 0 y 1000")
    Integer maxAdditionalUsers,
    @PositiveOrZero(message = "El precio mensual no puede ser negativo")
    @Digits(integer = 10, fraction = 2, message = "El precio mensual admite hasta 10 enteros y 2 decimales")
    BigDecimal monthlyPrice,
    @PositiveOrZero(message = "El precio anual no puede ser negativo")
    @Digits(integer = 10, fraction = 2, message = "El precio anual admite hasta 10 enteros y 2 decimales")
    BigDecimal yearlyPrice,
    @Min(value = 0, message = "Los documentos incluidos por año deben estar entre 0 y 1000000")
    @Max(value = 1_000_000, message = "Los documentos incluidos por año deben estar entre 0 y 1000000")
    Integer includedDocumentsPerYear,
    @NotNull(message = "Indica si el plan incluye facturación electrónica")
    Boolean billingIncluded,
    @Size(max = 5, message = "Un plan admite hasta 5 paquetes adicionales")
    @Valid
    List<@NotNull(message = "Un paquete adicional no puede ser nulo") ExtraPack> extraPacks
) {

    /** One extra pack: {@code documents} electronic documents for {@code price} COP. */
    public record ExtraPack(
        @NotNull(message = "La cantidad de documentos del paquete es obligatoria")
        @Min(value = 1, message = "Los documentos de un paquete deben estar entre 1 y 1000000")
        @Max(value = 1_000_000, message = "Los documentos de un paquete deben estar entre 1 y 1000000")
        Integer documents,
        @NotNull(message = "El precio del paquete es obligatorio")
        @PositiveOrZero(message = "El precio del paquete no puede ser negativo")
        @Digits(integer = 10, fraction = 2, message = "El precio del paquete admite hasta 10 enteros y 2 decimales")
        BigDecimal price
    ) {}

    public static final String DOCUMENTS_REQUIRED_MESSAGE =
            "Un plan con facturación electrónica debe indicar cuántos documentos incluye por año";

    /** A missing {@code billingIncluded} is reported by its own rule. */
    @JsonIgnore
    @AssertTrue(message = DOCUMENTS_REQUIRED_MESSAGE)
    public boolean isDocumentsDefinedWhenBillingIncluded() {
        return !Boolean.TRUE.equals(billingIncluded) || includedDocumentsPerYear != null;
    }

    /** Two packs with the same number of documents would collide on the unique key of the catalog. */
    @JsonIgnore
    @AssertTrue(message = "Los paquetes no pueden repetir la cantidad de documentos")
    public boolean isExtraPacksWithoutRepeatedDocuments() {
        return !hasRepeatedDocuments(extraPacks);
    }

    /** Same rule for callers of the facade that never went through Bean Validation. */
    public static boolean hasRepeatedDocuments(List<ExtraPack> packs) {
        if (packs == null) {
            return false;
        }
        var seen = new HashSet<Integer>();
        for (ExtraPack pack : packs) {
            if (pack != null && pack.documents() != null && !seen.add(pack.documents())) {
                return true;
            }
        }
        return false;
    }
}
