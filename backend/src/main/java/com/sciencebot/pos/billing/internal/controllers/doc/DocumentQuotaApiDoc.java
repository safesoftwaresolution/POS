package com.sciencebot.pos.billing.internal.controllers.doc;

import com.sciencebot.pos.billing.dto.DocumentQuotaDto;
import com.sciencebot.pos.billing.dto.GrantDocumentsRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

@Tag(name = "📄 Facturación Electrónica - Cupo de documentos",
        description = "Documentos electrónicos al año que incluye el plan del local, su consumo y los documentos extra")
public interface DocumentQuotaApiDoc {

    @Operation(summary = "Cupo de documentos de mi plan",
            description = """
                    Documentos que incluye el plan al año, extra asignados, usados y restantes en el año del cupo en
                    curso. El año empieza cuando la facturación electrónica del local se activa por primera vez y se
                    renueva cada 12 meses. Solo cuentan las facturas de producción (no las notas); una rechazada
                    devuelve su documento. Las sucursales de un negocio comparten el cupo del plan.
                    """)
    ResponseEntity<DocumentQuotaDto> getMine();

    @Operation(summary = "Cupo de documentos de un local (back office)",
            description = "Lo mismo que ve el local, para el SUPER_ADMIN.")
    ResponseEntity<DocumentQuotaDto> getForStore(Long storeId);

    @Operation(summary = "Asignar documentos extra a un local (back office)",
            description = """
                    Suma documentos al año del cupo en curso del plan del local (para todas sus sucursales), con un
                    motivo obligatorio que queda registrado. 409 si la facturación del local nunca se activó o si su
                    plan no tiene límite. Las facturas que quedaron bloqueadas no se emiten solas: se reintentan a mano.
                    """)
    ResponseEntity<DocumentQuotaDto> grant(Long storeId, GrantDocumentsRequest request, Authentication authentication);
}
