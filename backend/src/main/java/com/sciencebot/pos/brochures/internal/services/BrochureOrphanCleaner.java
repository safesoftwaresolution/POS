package com.sciencebot.pos.brochures.internal.services;

import com.sciencebot.pos.brochures.internal.repositories.StoreBrochureFileRepository;
import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.storage.StoredFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;

/**
 * Deletes from R2 the brochure objects no row references: a delete whose R2 call failed, a store that was
 * purged, an upload whose rollback cleanup failed. Only touches objects older than {@code retention-hours},
 * so a file that is being saved right now is never taken.
 */
@Component
class BrochureOrphanCleaner {

    private static final Logger log = LoggerFactory.getLogger(BrochureOrphanCleaner.class);

    private static final String PREFIX = BrochureServiceImpl.FOLDER_ROOT + "/";

    private final StorageFacade storage;
    private final StoreBrochureFileRepository files;
    private final Duration retention;

    BrochureOrphanCleaner(StorageFacade storage, StoreBrochureFileRepository files,
            @Value("${brochures.cleanup.retention-hours:24}") long retentionHours) {
        this.storage = storage;
        this.files = files;
        this.retention = Duration.ofHours(retentionHours);
    }

    @Scheduled(cron = "${brochures.cleanup.cron:0 45 3 * * *}")
    void scheduledRun() {
        try {
            cleanOrphans(Instant.now());
        } catch (Exception e) {
            log.warn("Limpieza de archivos huérfanos del catálogo omitida: {}", e.getMessage());
        }
    }

    /** @return how many objects were deleted */
    int cleanOrphans(Instant now) {
        Instant cutoff = now.minus(retention);
        Set<String> referenced = new HashSet<>(files.findAllFileKeys());
        int deleted = 0;
        for (StoredFile file : storage.listFiles(PREFIX)) {
            boolean old = file.lastModified() != null && file.lastModified().isBefore(cutoff);
            if (!old || referenced.contains(file.key())) {
                continue;
            }
            try {
                storage.deleteFile(file.key());
                deleted++;
            } catch (Exception e) {
                log.warn("No se pudo borrar el archivo huérfano {}: {}", file.key(), e.getMessage());
            }
        }
        if (deleted > 0) {
            log.info("Limpieza del catálogo: {} archivo(s) huérfano(s) borrado(s) de R2", deleted);
        }
        return deleted;
    }
}
