package com.sciencebot.pos.brochures.internal.controllers;

import com.sciencebot.pos.brochures.BrochureFacade;
import com.sciencebot.pos.brochures.PublicBrochureDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** No login: whoever has the code sees the store name and its files, nothing else. */
@RestController
@RequestMapping("/api/v1/public/brochures")
@Tag(name = "📎 Catálogo / Brochure", description = "Página pública del catálogo de un local")
public class PublicBrochureController {

    private final BrochureFacade brochures;

    public PublicBrochureController(BrochureFacade brochures) {
        this.brochures = brochures;
    }

    @GetMapping("/{code}")
    @Operation(summary = "Catálogo público de un local por su código",
            description = "404 si el código no existe o el local no está activo.")
    public ResponseEntity<PublicBrochureDto> get(@PathVariable String code) {
        // The administrator may delete or regenerate at any time: do not let a cache keep an old page alive.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(brochures.getPublic(code));
    }
}
