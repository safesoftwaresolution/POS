package com.sciencebot.pos.brochures.internal.services;

import com.sciencebot.pos.brochures.internal.repositories.StoreBrochureFileRepository;
import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.storage.StoredFile;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BrochureOrphanCleanerTest {

    private final StorageFacade storage = mock(StorageFacade.class);
    private final StoreBrochureFileRepository files = mock(StoreBrochureFileRepository.class);
    private final BrochureOrphanCleaner cleaner = new BrochureOrphanCleaner(storage, files, 24);
    private final Instant now = Instant.parse("2026-12-07T12:00:00Z");

    @Test
    void onlyOldObjectsNoRowReferences_areDeleted() {
        when(files.findAllFileKeys()).thenReturn(List.of("brochure/tienda-1/kept.pdf"));
        when(storage.listFiles("brochure/")).thenReturn(List.of(
                stored("brochure/tienda-1/kept.pdf", Duration.ofDays(3)),
                stored("brochure/tienda-1/orphan.pdf", Duration.ofDays(3)),
                stored("brochure/tienda-1/just-uploaded.pdf", Duration.ofHours(1))));

        int deleted = cleaner.cleanOrphans(now);

        assertThat(deleted).isEqualTo(1);
        verify(storage).deleteFile("brochure/tienda-1/orphan.pdf");
        verify(storage, never()).deleteFile("brochure/tienda-1/kept.pdf");
        verify(storage, never()).deleteFile("brochure/tienda-1/just-uploaded.pdf");
    }

    @Test
    void aFailingDeleteDoesNotStopTheRest() {
        when(files.findAllFileKeys()).thenReturn(List.of());
        when(storage.listFiles("brochure/")).thenReturn(List.of(
                stored("brochure/tienda-1/a.pdf", Duration.ofDays(2)),
                stored("brochure/tienda-1/b.pdf", Duration.ofDays(2))));
        doThrow(new IllegalStateException("r2")).when(storage).deleteFile("brochure/tienda-1/a.pdf");

        assertThat(cleaner.cleanOrphans(now)).isEqualTo(1);
        verify(storage).deleteFile("brochure/tienda-1/b.pdf");
    }

    @Test
    void codesAreRandom_twelveCharsWithoutLookAlikes() {
        Pattern allowed = Pattern.compile("[abcdefghjkmnpqrstuvwxyz23456789]{12}");
        var seen = new java.util.HashSet<String>();
        for (int i = 0; i < 500; i++) {
            String code = BrochureServiceImpl.newCode();
            assertThat(code).matches(allowed);
            seen.add(code);
        }
        assertThat(seen).hasSize(500);
    }

    @Test
    void titleFallsBackToTheFileNameWithoutExtension() {
        assertThat(BrochureServiceImpl.titleOf("  Temporada  ", "a.pdf")).isEqualTo("Temporada");
        assertThat(BrochureServiceImpl.titleOf(null, "Lista de precios.v2.pdf")).isEqualTo("Lista de precios.v2");
        assertThat(BrochureServiceImpl.titleOf("", null)).isEqualTo("Catálogo");
        assertThat(BrochureServiceImpl.titleOf("x".repeat(300), "a.pdf")).hasSize(120);
        verify(storage, never()).deleteFile(anyString());
    }

    private StoredFile stored(String key, Duration age) {
        return new StoredFile(key, "https://cdn.test/" + key, now.minus(age));
    }
}
