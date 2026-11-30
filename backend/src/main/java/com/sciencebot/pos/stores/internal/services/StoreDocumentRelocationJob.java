package com.sciencebot.pos.stores.internal.services;

import com.sciencebot.pos.storage.PrivateStorageFacade;
import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.storage.StoredFile;
import com.sciencebot.pos.stores.internal.entities.StoreDocumentEntity;
import com.sciencebot.pos.stores.internal.repositories.StoreDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Moves the KYC files uploaded before private storage out of the public bucket. Off by default; it runs once at
 * startup in the mode of {@code stores.document-relocation.mode}: {@code dry-run} only reports, {@code copy}
 * copies every file (also those without a row) and links the rows, and {@code delete-public} removes the public
 * originals whose copy is verified. Every mode can be repeated. File keys are never logged: while the original
 * exists, its key is enough to build the public link.
 */
@Component
public class StoreDocumentRelocationJob implements ApplicationRunner {

    /** Counts of one run; rows are identified by id. */
    public record Report(int publicFiles, int orphanFiles, List<Long> rowsWithUnexpectedUrl,
                         List<Long> rowsWithMissingFile, int copied, int linked, int deleted, int skipped,
                         int failed) {}

    private enum Mode { OFF, DRY_RUN, COPY, DELETE_PUBLIC }

    private static final Logger log = LoggerFactory.getLogger(StoreDocumentRelocationJob.class);

    private final Mode mode;
    private final StorageFacade storage;
    private final PrivateStorageFacade privateStorage;
    private final StoreDocumentRepository documents;

    public StoreDocumentRelocationJob(@Value("${stores.document-relocation.mode:off}") String mode,
                                      StorageFacade storage,
                                      PrivateStorageFacade privateStorage,
                                      StoreDocumentRepository documents) {
        this.mode = parse(mode);
        this.storage = storage;
        this.privateStorage = privateStorage;
        this.documents = documents;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (mode == Mode.OFF) {
            return;
        }
        if (!privateStorage.isAvailable()) {
            log.error("Document relocation ({}) not run: private storage is not configured", mode);
            return;
        }
        try {
            log.info("Document relocation ({}) finished: {}", mode, relocate());
        } catch (RuntimeException failure) {
            log.error("Document relocation ({}) failed: {}", mode, failure.getClass().getName());
        }
    }

    public Report relocate() {
        Set<String> publicKeys = Stream.of(StoreDocumentFiles.FOLDER + "/", StoreDocumentFiles.OLD_ROOT)
                .flatMap(prefix -> storage.listFiles(prefix).stream())
                .map(StoredFile::key)
                .filter(StoreDocumentFiles::isPublicDocumentKey)
                .collect(Collectors.toSet());
        Map<String, List<StoreDocumentEntity>> rowsByPublicKey = new HashMap<>();
        List<Long> unexpected = new ArrayList<>();
        List<Long> missing = new ArrayList<>();
        for (StoreDocumentEntity row : documents.findAll()) {
            String publicKey = StoreDocumentFiles.publicKeyOf(row.getDocumentUrl()).orElse(null);
            if (publicKey != null) {
                rowsByPublicKey.computeIfAbsent(publicKey, k -> new ArrayList<>()).add(row);
            }
            if (row.getDocumentKey() == null) {
                if (publicKey == null) {
                    unexpected.add(row.getId());
                } else if (!publicKeys.contains(publicKey)) {
                    missing.add(row.getId());
                }
            }
        }
        Set<String> orphans = new HashSet<>(publicKeys);
        orphans.removeAll(rowsByPublicKey.keySet());

        int copied = 0;
        int linked = 0;
        int deleted = 0;
        int skipped = 0;
        int failed = 0;
        if (mode == Mode.COPY || mode == Mode.DELETE_PUBLIC) {
            for (String publicKey : publicKeys) {
                List<StoreDocumentEntity> rows = rowsByPublicKey.getOrDefault(publicKey, List.of());
                try {
                    if (mode == Mode.COPY) {
                        String privateKey = privateStorage.importPublicFile(publicKey);
                        copied++;
                        for (StoreDocumentEntity row : rows) {
                            if (row.getDocumentKey() == null) {
                                linked += documents.linkPrivateKey(row.getId(), privateKey);
                            }
                        }
                    } else if (rows.stream().allMatch(row -> row.getDocumentKey() != null)
                            && privateStorage.hasCopyOfPublicFile(publicKey)) {
                        storage.deleteFile(publicKey);
                        deleted++;
                    } else {
                        skipped++;
                    }
                } catch (RuntimeException failure) {
                    failed++;
                    log.warn("Document relocation ({}) failed for rows {}: {}", mode,
                            rows.stream().map(StoreDocumentEntity::getId).toList(), failure.getClass().getName());
                }
            }
        }
        return new Report(publicKeys.size(), orphans.size(), unexpected, missing, copied, linked, deleted, skipped,
                failed);
    }

    private static Mode parse(String value) {
        String normalized = value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "", "off" -> Mode.OFF;
            case "dry-run" -> Mode.DRY_RUN;
            case "copy" -> Mode.COPY;
            case "delete-public" -> Mode.DELETE_PUBLIC;
            default -> throw new IllegalArgumentException(
                    "stores.document-relocation.mode must be off, dry-run, copy or delete-public: " + value);
        };
    }
}
