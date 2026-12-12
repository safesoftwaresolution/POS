package com.sciencebot.pos.backoffice.internal.controllers;

import com.sciencebot.pos.backoffice.BackofficeActivityDto;
import com.sciencebot.pos.backoffice.BackofficeActivityEventDto;
import com.sciencebot.pos.backoffice.internal.repositories.BackofficeActivityDao;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/backoffice/activity")
@PreAuthorize("hasRole('SUPER_ADMIN')")
@Tag(name = "Back Office - Actividad diaria", description = "Quién vendió y quién hizo qué en un día (solo lectura)")
public class BackofficeActivityController {

    private final BackofficeActivityDao activityDao;

    public BackofficeActivityController(BackofficeActivityDao activityDao) {
        this.activityDao = activityDao;
    }

    @GetMapping
    @Operation(summary = "Ventas y actividad de un día",
            description = "Lo vendido por cada local y por cada persona en la fecha dada (yyyy-MM-dd).")
    public ResponseEntity<BackofficeActivityDto> day(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(activityDao.day(date));
    }

    @GetMapping("/stores/{storeId}/users/{userId}")
    @Operation(summary = "Lo que hizo una persona en un local ese día", description = "En orden de hora.")
    public ResponseEntity<List<BackofficeActivityEventDto>> events(
            @PathVariable Long storeId,
            @PathVariable Long userId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(activityDao.events(date, storeId, userId));
    }
}
