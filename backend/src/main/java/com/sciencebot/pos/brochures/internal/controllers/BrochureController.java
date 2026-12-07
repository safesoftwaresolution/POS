package com.sciencebot.pos.brochures.internal.controllers;

import com.sciencebot.pos.brochures.BrochureFacade;
import com.sciencebot.pos.brochures.BrochureFileDto;
import com.sciencebot.pos.brochures.BrochureLinkDto;
import com.sciencebot.pos.brochures.ReorderBrochuresCommand;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/brochures")
@PreAuthorize("hasRole('ADMINISTRATOR')")
@Tag(name = "📎 Catálogo / Brochure", description = "Archivos del catálogo del local y su dirección pública. Solo ADMINISTRATOR.")
public class BrochureController {

    private final BrochureFacade brochures;

    public BrochureController(BrochureFacade brochures) {
        this.brochures = brochures;
    }

    @GetMapping
    @Operation(summary = "Listar los archivos del catálogo del local, en orden")
    public List<BrochureFileDto> list() {
        return brochures.list();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Subir un archivo (PDF o imagen) al catálogo",
            description = "Se guarda en R2 bajo brochure/tienda-{id}/. Máximo 10 archivos por local.")
    public BrochureFileDto upload(@RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title) {
        return brochures.upload(file, title);
    }

    @PutMapping("/order")
    @Operation(summary = "Ordenar los archivos", description = "Recibe los ids de todos los archivos, en el orden deseado.")
    public List<BrochureFileDto> reorder(@Valid @RequestBody ReorderBrochuresCommand command) {
        return brochures.reorder(command.ids());
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Eliminar un archivo del catálogo y de R2")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        brochures.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/link")
    @Operation(summary = "Código de la página pública del local (se crea la primera vez)")
    public BrochureLinkDto link() {
        return brochures.getLink();
    }

    @PostMapping("/link/regenerate")
    @Operation(summary = "Generar un código nuevo", description = "La dirección anterior deja de funcionar.")
    public BrochureLinkDto regenerate() {
        return brochures.regenerateLink();
    }
}
