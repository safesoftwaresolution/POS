package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.purchaseimports.InvoiceDraftDto;
import com.sciencebot.pos.purchaseimports.InvoiceDraftDto.Alert;
import com.sciencebot.pos.purchaseimports.InvoiceDraftDto.Line;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Turns the untrusted model answers (one per request) into a clean, bounded draft. Anything that cannot be
 * read with certainty becomes null: the person reviewing fills it in. Nothing is ever rounded or guessed.
 */
final class DraftNormalizer {
    static final int MAX_LINES = 200;
    private static final BigDecimal MAX_NUMBER = BigDecimal.valueOf(2_000_000_000L);
    private static final int MAX_DECIMALS = 4;
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
            DateTimeFormatter.ofPattern("uuuu-M-d").withResolverStyle(ResolverStyle.STRICT),
            DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT));

    private DraftNormalizer() {
    }

    static InvoiceDraftDto normalize(List<JsonNode> parts, List<String> photoHashes) {
        if (isNotAnInvoice(parts.getFirst())) {
            throw new IllegalArgumentException("La foto no parece una factura. Intenta con otra");
        }
        var alerts = new ArrayList<Alert>();
        var lines = lines(parts, alerts);
        BigDecimal subtotal = last(parts, part -> amount(part.path("subtotal")));
        BigDecimal tax = last(parts, part -> amount(part.path("tax")));
        BigDecimal discount = last(parts, part -> amount(part.path("discount")));
        BigDecimal total = last(parts, part -> amount(part.path("total")));
        String supplierName = first(parts, part -> text(part.path("supplierName"), 150));
        String invoiceNumber = first(parts, part -> text(part.path("invoiceNumber"), 50));

        if (supplierName == null) {
            alerts.add(new Alert("supplier", null, "No se pudo leer el proveedor: elígelo tú."));
        }
        if (invoiceNumber == null) {
            alerts.add(new Alert("invoiceNumber", null, "No se encontró el número de factura: revísalo."));
        }
        checkTotal(lines, subtotal, tax, discount, total, alerts);
        if (parts.size() > 1) {
            alerts.add(new Alert("photos", null,
                    "La factura se leyó en varias partes: revisa que no haya líneas repetidas."));
        }
        return new InvoiceDraftDto(supplierName, first(parts, part -> taxId(part.path("supplierTaxId"))),
                invoiceNumber, first(parts, part -> date(part.path("issueDate"))), subtotal, tax, discount, total,
                first(parts, part -> part.path("pricesIncludeTax").isBoolean()
                        ? part.path("pricesIncludeTax").asBoolean() : null),
                List.copyOf(lines), List.copyOf(alerts), List.copyOf(photoHashes), null);
    }

    private static boolean isNotAnInvoice(JsonNode part) {
        return part.path("isInvoice").isBoolean() && !part.path("isInvoice").asBoolean();
    }

    private static List<Line> lines(List<JsonNode> parts, List<Alert> alerts) {
        var lines = new ArrayList<Line>();
        for (JsonNode part : parts) {
            JsonNode items = part.path("lines");
            if (!items.isArray()) {
                continue;
            }
            for (JsonNode item : items) {
                String description = text(item.path("description"), 200);
                if (description == null || description.length() < 2) {
                    continue;
                }
                if (lines.size() == MAX_LINES) {
                    alerts.add(new Alert("lines", null,
                            "La factura tiene más de " + MAX_LINES + " líneas: las demás no se cargaron."));
                    return lines;
                }
                Line line = line(item, description);
                checkLine(line, lines.size(), alerts);
                lines.add(line);
            }
        }
        if (lines.isEmpty()) {
            alerts.add(new Alert("lines", null, "No se pudieron leer las líneas de la factura."));
        }
        return lines;
    }

    private static Line line(JsonNode item, String description) {
        BigDecimal quantity = amount(item.path("quantity"));
        if (quantity != null && quantity.signum() == 0) {
            quantity = null;
        }
        return new Line(description, quantity, text(item.path("unit"), 20),
                amount(item.path("unitPrice")), amount(item.path("lineTotal")),
                rate(item.path("taxRate")), amount(item.path("discount")),
                quantity != null && quantity.stripTrailingZeros().scale() <= 0);
    }

    private static void checkLine(Line line, int index, List<Alert> alerts) {
        if (!line.wholeQuantity()) {
            alerts.add(new Alert("quantity", index, line.quantity() == null
                    ? "No se pudo leer la cantidad: escríbela tú."
                    : "La cantidad tiene decimales: conviértela a una unidad entera o excluye la línea."));
        }
        if (line.quantity() == null || line.unitPrice() == null || line.lineTotal() == null) {
            return;
        }
        BigDecimal gross = line.quantity().multiply(line.unitPrice());
        BigDecimal net = line.discount() == null ? gross : gross.subtract(line.discount());
        if (differs(gross, line.lineTotal(), 1) && differs(net, line.lineTotal(), 1)) {
            alerts.add(new Alert("lineTotal", index, "Cantidad por precio no da el total de la línea: revísala."));
        }
    }

    private static void checkTotal(List<Line> lines, BigDecimal subtotal, BigDecimal tax, BigDecimal discount,
            BigDecimal total, List<Alert> alerts) {
        if (total == null) {
            alerts.add(new Alert("total", null, "No se pudo leer el total: revísalo en la foto."));
            return;
        }
        if (subtotal != null && tax != null) {
            BigDecimal gross = subtotal.add(tax);
            BigDecimal net = discount == null ? gross : gross.subtract(discount);
            if (differs(gross, total, 1) && differs(net, total, 1)) {
                alerts.add(new Alert("total", null, "El total no coincide con subtotal más IVA: revísalo."));
            }
            return;
        }
        if (lines.isEmpty() || lines.stream().anyMatch(line -> line.lineTotal() == null)) {
            return;
        }
        BigDecimal sum = lines.stream().map(Line::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (differs(sum, total, 2)) {
            alerts.add(new Alert("total", null, "La suma de las líneas no coincide con el total: revísalas."));
        }
    }

    /** More than {@code percent} of the expected value apart, ignoring differences of one peso. */
    private static boolean differs(BigDecimal calculated, BigDecimal expected, int percent) {
        BigDecimal tolerance = expected.multiply(BigDecimal.valueOf(percent)).movePointLeft(2).max(BigDecimal.ONE);
        return calculated.subtract(expected).abs().compareTo(tolerance) > 0;
    }

    private static <T> T first(List<JsonNode> parts, Function<JsonNode, T> read) {
        for (JsonNode part : parts) {
            T value = read.apply(part);
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    /** Totals are printed at the end of the document, so the last part that has them wins. */
    private static <T> T last(List<JsonNode> parts, Function<JsonNode, T> read) {
        return first(parts.reversed(), read);
    }

    private static String text(JsonNode node, int maxLength) {
        if (!node.isString()) {
            return null;
        }
        String clean = node.asString().replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
        if (clean.isEmpty()) {
            return null;
        }
        return clean.length() > maxLength ? clean.substring(0, maxLength).strip() : clean;
    }

    private static String taxId(JsonNode node) {
        String value = text(node, 30);
        if (value == null) {
            return null;
        }
        String clean = value.replaceAll("[^\\d-]", "").replaceAll("^-+|-+$", "");
        return clean.isEmpty() ? null : clean;
    }

    /** Only real JSON numbers: a text such as "1.000" is ambiguous (one thousand or one). */
    private static BigDecimal amount(JsonNode node) {
        if (!node.isNumber()) {
            return null;
        }
        BigDecimal value = node.decimalValue();
        if (value.signum() < 0 || value.compareTo(MAX_NUMBER) > 0
                || value.stripTrailingZeros().scale() > MAX_DECIMALS) {
            return null;
        }
        return value;
    }

    private static BigDecimal rate(JsonNode node) {
        BigDecimal value = amount(node);
        return value == null || value.compareTo(BigDecimal.valueOf(100)) > 0 ? null : value;
    }

    private static LocalDate date(JsonNode node) {
        String value = text(node, 10);
        if (value == null) {
            return null;
        }
        for (DateTimeFormatter format : DATE_FORMATS) {
            try {
                return LocalDate.parse(value, format);
            } catch (DateTimeParseException ignored) {
                // Try the next accepted format.
            }
        }
        return null;
    }
}
