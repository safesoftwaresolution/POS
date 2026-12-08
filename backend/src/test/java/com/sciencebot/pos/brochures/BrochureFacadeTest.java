package com.sciencebot.pos.brochures;

import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.storage.StorageUploadResult;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The store's catalog files: where they go, who sees them, and what deleting does to R2. */
@SpringBootTest
class BrochureFacadeTest {

    private static final AtomicLong STORES = new AtomicLong(81_000);

    @Autowired
    private BrochureFacade brochures;
    @MockitoBean
    private StorageFacade storage;
    @MockitoBean
    private StoreFacade stores;

    private long store;

    @BeforeEach
    void setUp() {
        store = STORES.incrementAndGet();
        TenantContext.setStoreId(store);
        when(storage.uploadFile(any(), anyString())).thenAnswer(call -> {
            String key = call.getArgument(1) + "/" + UUID.randomUUID() + ".pdf";
            MultipartFile file = call.getArgument(0);
            return new StorageUploadResult(key, "https://cdn.test/" + key, file.getOriginalFilename(), 3L,
                    "application/pdf");
        });
        when(stores.getStoreStatus(any())).thenReturn("ACTIVE");
        when(stores.getById(any())).thenAnswer(call -> storeNamed("Tienda " + call.getArgument(0)));
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void aFileGoesToTheBrochureFolderOfItsStore_andTakesTheNextPosition() {
        BrochureFileDto first = brochures.upload(pdf("Lista de precios.pdf"), null);
        BrochureFileDto second = brochures.upload(pdf("otro.pdf"), "  Temporada  ");

        ArgumentCaptor<String> folder = ArgumentCaptor.forClass(String.class);
        verify(storage, org.mockito.Mockito.times(2)).uploadFile(any(), folder.capture());
        assertThat(folder.getAllValues()).containsOnly("brochure/tienda-" + store);
        assertThat(first.title()).isEqualTo("Lista de precios");
        assertThat(second.title()).isEqualTo("Temporada");
        assertThat(first.position()).isEqualTo(1);
        assertThat(second.position()).isEqualTo(2);
        assertThat(brochures.list()).extracting(BrochureFileDto::id).containsExactly(first.id(), second.id());
    }

    @Test
    void aStoreNeverSeesAnotherStoresFiles_orDeletesThem() {
        BrochureFileDto mine = brochures.upload(pdf("a.pdf"), null);

        TenantContext.setStoreId(STORES.incrementAndGet());
        assertThat(brochures.list()).isEmpty();
        assertThatThrownBy(() -> brochures.delete(mine.id())).isInstanceOf(EntityNotFoundException.class);
        verify(storage, never()).deleteFile(anyString());

        TenantContext.setStoreId(store);
        assertThat(brochures.list()).hasSize(1);
    }

    @Test
    void theStoreCannotHoldMoreThanTenFiles() {
        for (int i = 0; i < 10; i++) {
            brochures.upload(pdf("f" + i + ".pdf"), null);
        }

        assertThatThrownBy(() -> brochures.upload(pdf("11.pdf"), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("10");
        verify(storage, org.mockito.Mockito.times(10)).uploadFile(any(), anyString());
    }

    @Test
    void reorderingNeedsExactlyTheStoresFiles() {
        Long a = brochures.upload(pdf("a.pdf"), null).id();
        Long b = brochures.upload(pdf("b.pdf"), null).id();
        Long c = brochures.upload(pdf("c.pdf"), null).id();

        assertThatThrownBy(() -> brochures.reorder(List.of(a, b))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> brochures.reorder(List.of(a, a, b))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> brochures.reorder(List.of(a, b, 999_999L)))
                .isInstanceOf(IllegalArgumentException.class);

        brochures.reorder(List.of(c, a, b));
        assertThat(brochures.list()).extracting(BrochureFileDto::id).containsExactly(c, a, b);
        assertThat(brochures.list()).extracting(BrochureFileDto::position).containsExactly(1, 2, 3);
    }

    @Test
    void deletingRemovesTheRow_andTheObjectInR2() {
        BrochureFileDto file = brochures.upload(pdf("a.pdf"), null);
        String key = file.url().substring("https://cdn.test/".length());

        brochures.delete(file.id());

        assertThat(brochures.list()).isEmpty();
        verify(storage).deleteFile(key);
    }

    @Test
    void anR2FailureWhileDeletingDoesNotUndoTheDelete() {
        BrochureFileDto file = brochures.upload(pdf("a.pdf"), null);
        org.mockito.Mockito.doThrow(new IllegalStateException("r2 down")).when(storage).deleteFile(anyString());

        brochures.delete(file.id());

        assertThat(brochures.list()).isEmpty();
    }

    @Test
    void anUploadThatCannotBeSaved_leavesNoObjectBehind() {
        org.mockito.Mockito.doReturn(
                new StorageUploadResult("brochure/dup.pdf", "https://cdn.test/brochure/dup.pdf", "x.pdf", 3L,
                        "application/pdf")).when(storage).uploadFile(any(), anyString());
        brochures.upload(pdf("x.pdf"), null);

        // Same key twice violates the unique key of the table: the second object must be cleaned up.
        assertThatThrownBy(() -> brochures.upload(pdf("x.pdf"), null)).isInstanceOf(RuntimeException.class);
        verify(storage).deleteFile(eq("brochure/dup.pdf"));
    }

    @Test
    void thePublicPageShowsTheFilesInOrder_underTheRandomCode() {
        Long a = brochures.upload(pdf("a.pdf"), "Primero").id();
        Long b = brochures.upload(pdf("b.pdf"), "Segundo").id();
        brochures.reorder(List.of(b, a));

        String code = brochures.getLink().code();
        PublicBrochureDto page = brochures.getPublic(code);

        assertThat(code).hasSize(12).matches("[a-z0-9]+");
        assertThat(brochures.getLink().code()).isEqualTo(code);
        assertThat(page.storeName()).isEqualTo("Tienda " + store);
        assertThat(page.files()).extracting(PublicBrochureDto.File::title).containsExactly("Segundo", "Primero");
    }

    @Test
    void regeneratingTheCodeCutsOffTheOldAddress() {
        String old = brochures.getLink().code();

        String fresh = brochures.regenerateLink().code();

        assertThat(fresh).isNotEqualTo(old);
        assertThat(brochures.getLink().code()).isEqualTo(fresh);
        assertThatThrownBy(() -> brochures.getPublic(old)).isInstanceOf(EntityNotFoundException.class);
        assertThat(brochures.getPublic(fresh).storeName()).isEqualTo("Tienda " + store);
    }

    @Test
    void anUnknownCode_orAStoreThatIsNotActive_showsNothing() {
        String code = brochures.getLink().code();

        assertThatThrownBy(() -> brochures.getPublic("zzzzzzzzzzzz")).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> brochures.getPublic("corto")).isInstanceOf(EntityNotFoundException.class);
        assertThatThrownBy(() -> brochures.getPublic(null)).isInstanceOf(EntityNotFoundException.class);

        when(stores.getStoreStatus(any())).thenReturn("SUSPENDED");
        assertThatThrownBy(() -> brochures.getPublic(code)).isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    void withoutAStoreInTheSession_nothingIsAllowed() {
        TenantContext.clear();

        assertThatThrownBy(() -> brochures.list())
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        assertThatThrownBy(() -> brochures.getLink())
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    private static MultipartFile pdf(String name) {
        return new MockMultipartFile("file", name, "application/pdf", new byte[] {1, 2, 3});
    }

    private static StoreDto storeNamed(String name) {
        return new StoreDto(1L, name, null, null, null, null, null, null, null, "ACTIVE", true, null, null, null,
                null, null, List.of(), List.of());
    }
}
