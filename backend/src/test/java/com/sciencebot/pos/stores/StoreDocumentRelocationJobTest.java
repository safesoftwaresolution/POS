package com.sciencebot.pos.stores;

import com.sciencebot.pos.storage.PrivateStorageFacade;
import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.storage.StoredFile;
import com.sciencebot.pos.stores.internal.entities.StoreDocumentEntity;
import com.sciencebot.pos.stores.internal.repositories.StoreDocumentRepository;
import com.sciencebot.pos.stores.internal.services.StoreDocumentRelocationJob;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class StoreDocumentRelocationJobTest {

    private final StorageFacade storage = mock(StorageFacade.class);
    private final PrivateStorageFacade privateStorage = mock(PrivateStorageFacade.class);
    private final StoreDocumentRepository documents = mock(StoreDocumentRepository.class);

    @BeforeEach
    void setUp() {
        when(privateStorage.isAvailable()).thenReturn(true);
    }

    @Test
    void dryRunReportsWithoutWritingAnything() {
        publicFiles("documentos/a.pdf", "documentos/orphan.pdf");
        rows(row(1, "https://cdn.test/documentos/a.pdf", null),
                row(2, "https://cdn.test/documentos/missing.pdf", null),
                row(3, "https://elsewhere.test/file.pdf", null));

        var report = job("dry-run").relocate();

        assertEquals(2, report.publicFiles());
        assertEquals(1, report.orphanFiles());
        assertEquals(List.of(2L), report.rowsWithMissingFile());
        assertEquals(List.of(3L), report.rowsWithUnexpectedUrl());
        verify(privateStorage, never()).importPublicFile(anyString());
        verify(documents, never()).linkPrivateKey(anyLong(), anyString());
        verify(storage, never()).deleteFile(anyString());
    }

    @Test
    void copyLinksOnlyTheRowsWhoseCopySucceeded_andCopiesOrphansToo() {
        publicFiles("documentos/a.pdf", "documentos/broken.pdf", "documentos/orphan.pdf");
        rows(row(1, "https://cdn.test/documentos/a.pdf", null),
                row(2, "https://cdn.test/documentos/broken.pdf", null));
        when(privateStorage.importPublicFile("documentos/a.pdf")).thenReturn("private/documentos/a.pdf");
        when(privateStorage.importPublicFile("documentos/broken.pdf")).thenThrow(new IllegalStateException("x"));
        when(privateStorage.importPublicFile("documentos/orphan.pdf")).thenReturn("private/documentos/orphan.pdf");

        var report = job("copy").relocate();

        verify(documents).linkPrivateKey(1L, "private/documentos/a.pdf");
        verify(documents, never()).linkPrivateKey(org.mockito.ArgumentMatchers.eq(2L), anyString());
        assertEquals(2, report.copied());
        assertEquals(1, report.failed());
        verify(storage, never()).deleteFile(anyString());
    }

    @Test
    void deletePublicRemovesOnlyVerifiedCopiesWhoseRowsAreLinked() {
        publicFiles("documentos/linked.pdf", "documentos/unlinked.pdf", "documentos/uncopied.pdf",
                "documentos/orphan.pdf");
        rows(row(1, "https://cdn.test/documentos/linked.pdf", "private/documentos/linked.pdf"),
                row(2, "https://cdn.test/documentos/unlinked.pdf", null),
                row(3, "https://cdn.test/documentos/uncopied.pdf", "private/documentos/uncopied.pdf"));
        when(privateStorage.hasCopyOfPublicFile(anyString())).thenReturn(true);
        when(privateStorage.hasCopyOfPublicFile("documentos/uncopied.pdf")).thenReturn(false);

        var report = job("delete-public").relocate();

        verify(storage).deleteFile("documentos/linked.pdf");
        verify(storage).deleteFile("documentos/orphan.pdf");
        verify(storage, never()).deleteFile("documentos/unlinked.pdf");
        verify(storage, never()).deleteFile("documentos/uncopied.pdf");
        assertEquals(2, report.deleted());
        assertEquals(2, report.skipped());
    }

    @Test
    void relocatesTheOlderPerStoreFolderToo_andNothingElseUnderThatPrefix() {
        publicFiles();
        when(storage.listFiles("stores/")).thenReturn(Stream.of("stores/3/documents/old.pdf", "stores/3/logo.png")
                .map(key -> new StoredFile(key, "https://cdn.test/" + key, Instant.EPOCH)).toList());
        rows(row(1, "https://cdn.test/stores/3/documents/old.pdf", null));
        when(privateStorage.importPublicFile("stores/3/documents/old.pdf"))
                .thenReturn("private/stores/3/documents/old.pdf");

        var report = job("copy").relocate();

        verify(documents).linkPrivateKey(1L, "private/stores/3/documents/old.pdf");
        verify(privateStorage, never()).importPublicFile("stores/3/logo.png");
        assertEquals(1, report.publicFiles());
        assertEquals(List.of(), report.rowsWithUnexpectedUrl());
    }

    @Test
    void doesNothingWhenOffOrWithoutPrivateStorage() {
        job("off").run(null);
        job("").run(null);
        verifyNoInteractions(storage, documents, privateStorage);

        when(privateStorage.isAvailable()).thenReturn(false);
        job("delete-public").run(null);

        verifyNoInteractions(storage, documents);
    }

    @Test
    void aFailureNeverStopsTheApplication() {
        when(storage.listFiles(any())).thenThrow(new IllegalStateException("provider"));

        job("copy").run(null);
    }

    @Test
    void anUnknownModeFailsAtStartup() {
        assertThrows(IllegalArgumentException.class, () -> job("delete"));
    }

    private StoreDocumentRelocationJob job(String mode) {
        return new StoreDocumentRelocationJob(mode, storage, privateStorage, documents);
    }

    private void publicFiles(String... keys) {
        when(storage.listFiles("documentos/")).thenReturn(Arrays.stream(keys)
                .map(key -> new StoredFile(key, "https://cdn.test/" + key, Instant.EPOCH)).toList());
    }

    private void rows(StoreDocumentEntity... entities) {
        when(documents.findAll()).thenReturn(List.of(entities));
    }

    private static StoreDocumentEntity row(long id, String url, String key) {
        var entity = new StoreDocumentEntity();
        entity.setId(id);
        entity.setDocumentUrl(url);
        entity.setDocumentKey(key);
        return entity;
    }
}
