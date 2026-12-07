package com.sciencebot.pos.brochures.internal.services;

import com.sciencebot.pos.brochures.BrochureFacade;
import com.sciencebot.pos.brochures.BrochureFileDto;
import com.sciencebot.pos.brochures.BrochureLinkDto;
import com.sciencebot.pos.brochures.PublicBrochureDto;
import com.sciencebot.pos.brochures.internal.entities.StoreBrochureFile;
import com.sciencebot.pos.brochures.internal.entities.StoreBrochureLink;
import com.sciencebot.pos.brochures.internal.repositories.StoreBrochureFileRepository;
import com.sciencebot.pos.brochures.internal.repositories.StoreBrochureLinkRepository;
import com.sciencebot.pos.config.tenant.TenantContext;
import com.sciencebot.pos.storage.StorageFacade;
import com.sciencebot.pos.storage.StorageUploadResult;
import com.sciencebot.pos.stores.StoreDto;
import com.sciencebot.pos.stores.StoreFacade;
import jakarta.persistence.EntityNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
class BrochureServiceImpl implements BrochureFacade {

    private static final Logger log = LoggerFactory.getLogger(BrochureServiceImpl.class);

    static final int MAX_FILES_PER_STORE = 10;
    static final int MAX_TITLE_LENGTH = 120;
    static final String FOLDER_ROOT = "brochure";

    /** No look-alike characters (0/o, 1/l/i): the code gets typed and read aloud. */
    private static final String CODE_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    static final int CODE_LENGTH = 12;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final StoreBrochureFileRepository files;
    private final StoreBrochureLinkRepository links;
    private final StorageFacade storage;
    private final StoreFacade stores;

    BrochureServiceImpl(StoreBrochureFileRepository files, StoreBrochureLinkRepository links, StorageFacade storage,
            StoreFacade stores) {
        this.files = files;
        this.links = links;
        this.storage = storage;
        this.stores = stores;
    }

    /** The folder of a store inside the brochure root: {@code brochure/tienda-7}. */
    static String folderOf(Long storeId) {
        return FOLDER_ROOT + "/tienda-" + storeId;
    }

    @Override
    public List<BrochureFileDto> list() {
        return files.findByStoreIdOrderByPositionAscIdAsc(requireStore()).stream().map(BrochureServiceImpl::toDto)
                .toList();
    }

    @Override
    @Transactional
    public BrochureFileDto upload(MultipartFile file, String title) {
        Long storeId = requireStore();
        if (files.countByStoreId(storeId) >= MAX_FILES_PER_STORE) {
            throw new IllegalArgumentException(
                    "Cada local puede tener hasta " + MAX_FILES_PER_STORE + " archivos en su catálogo.");
        }
        StorageUploadResult uploaded = storage.uploadFile(file, folderOf(storeId));
        try {
            StoreBrochureFile entity = new StoreBrochureFile();
            entity.setStoreId(storeId);
            entity.setTitle(titleOf(title, uploaded.originalFilename()));
            entity.setFileKey(uploaded.key());
            entity.setFileUrl(uploaded.url());
            entity.setContentType(uploaded.contentType());
            entity.setSizeBytes(uploaded.sizeBytes());
            entity.setPosition(files.maxPosition(storeId) + 1);
            entity.setCreatedAt(LocalDateTime.now());
            return toDto(files.saveAndFlush(entity));
        } catch (RuntimeException e) {
            // The row did not reach the database: the object just uploaded would be orphaned.
            deleteQuietly(uploaded.key());
            throw e;
        }
    }

    @Override
    @Transactional
    public List<BrochureFileDto> reorder(List<Long> ids) {
        Long storeId = requireStore();
        List<StoreBrochureFile> current = files.findByStoreIdOrderByPositionAscIdAsc(storeId);
        if (ids == null || ids.size() != current.size()
                || !new HashSet<>(ids).equals(current.stream().map(StoreBrochureFile::getId).collect(Collectors.toSet()))) {
            throw new IllegalArgumentException("El orden debe incluir exactamente los archivos del catálogo, sin repetir.");
        }
        Map<Long, StoreBrochureFile> byId = current.stream().collect(Collectors.toMap(StoreBrochureFile::getId, f -> f));
        for (int i = 0; i < ids.size(); i++) {
            byId.get(ids.get(i)).setPosition(i + 1);
        }
        return ids.stream().map(byId::get).map(BrochureServiceImpl::toDto).toList();
    }

    @Override
    @Transactional
    public void delete(Long id) {
        StoreBrochureFile file = files.findByIdAndStoreId(id, requireStore())
                .orElseThrow(() -> new EntityNotFoundException("Archivo no encontrado: " + id));
        String key = file.getFileKey();
        files.delete(file);
        // The object goes only if the delete commits: a rolled-back row must keep its file.
        runAfterCommit(() -> deleteQuietly(key));
    }

    @Override
    @Transactional
    public BrochureLinkDto getLink() {
        Long storeId = requireStore();
        return new BrochureLinkDto(links.findById(storeId).orElseGet(() -> newLink(storeId)).getPublicCode());
    }

    @Override
    @Transactional
    public BrochureLinkDto regenerateLink() {
        Long storeId = requireStore();
        StoreBrochureLink link = links.findById(storeId).orElseGet(() -> newLink(storeId));
        link.setPublicCode(newCode());
        return new BrochureLinkDto(links.saveAndFlush(link).getPublicCode());
    }

    @Override
    public PublicBrochureDto getPublic(String code) {
        if (code == null || code.length() != CODE_LENGTH) {
            throw new EntityNotFoundException("Catálogo no encontrado");
        }
        StoreBrochureLink link = links.findByPublicCode(code)
                .orElseThrow(() -> new EntityNotFoundException("Catálogo no encontrado"));
        // A store that is not operating (pending, suspended, rejected) shows nothing, same as an unknown code.
        if (!"ACTIVE".equals(stores.getStoreStatus(link.getStoreId()))) {
            throw new EntityNotFoundException("Catálogo no encontrado");
        }
        StoreDto store = stores.getById(link.getStoreId());
        List<PublicBrochureDto.File> shown = files.findByStoreIdOrderByPositionAscIdAsc(link.getStoreId()).stream()
                .map(f -> new PublicBrochureDto.File(f.getTitle(), f.getFileUrl(), f.getContentType())).toList();
        return new PublicBrochureDto(store.name(), shown);
    }

    private StoreBrochureLink newLink(Long storeId) {
        StoreBrochureLink link = new StoreBrochureLink();
        link.setStoreId(storeId);
        link.setPublicCode(newCode());
        link.setCreatedAt(LocalDateTime.now());
        return links.saveAndFlush(link);
    }

    static String newCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }

    static String titleOf(String requested, String originalFilename) {
        String title = requested == null ? "" : requested.trim();
        if (title.isEmpty() && originalFilename != null) {
            title = originalFilename.trim();
            int dot = title.lastIndexOf('.');
            if (dot > 0) {
                title = title.substring(0, dot);
            }
        }
        if (title.isEmpty()) {
            title = "Catálogo";
        }
        return title.length() > MAX_TITLE_LENGTH ? title.substring(0, MAX_TITLE_LENGTH) : title;
    }

    private static Long requireStore() {
        Long storeId = TenantContext.getStoreId();
        if (storeId == null) {
            throw new org.springframework.security.access.AccessDeniedException("Sin local en la sesión");
        }
        return storeId;
    }

    private static BrochureFileDto toDto(StoreBrochureFile f) {
        return new BrochureFileDto(f.getId(), f.getTitle(), f.getFileUrl(), f.getContentType(), f.getSizeBytes(),
                f.getPosition());
    }

    private void deleteQuietly(String key) {
        try {
            storage.deleteFile(key);
        } catch (RuntimeException e) {
            log.warn("No se pudo borrar un archivo del catálogo en R2 (lo limpiará la tarea de huérfanos): {}",
                    e.getClass().getName());
        }
    }

    private static void runAfterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
