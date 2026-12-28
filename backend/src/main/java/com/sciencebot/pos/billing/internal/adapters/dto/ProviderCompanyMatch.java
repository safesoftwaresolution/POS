package com.sciencebot.pos.billing.internal.adapters.dto;

/**
 * Empresa que ya existe en el proveedor con el NIT buscado. {@code linkable} dice si se puede asociar sola a un local:
 * solo si está activa, no es la empresa principal de la plataforma y aún no empieza su habilitación ante la DIAN. Una
 * empresa habilitada (o en trámite) ya puede facturar: asociarla con solo escribir su NIT permitiría emitir a nombre
 * de otro negocio, así que la asocia el SUPER_ADMIN.
 */
public record ProviderCompanyMatch(String companyId, boolean linkable) {}
