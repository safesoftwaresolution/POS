package com.sciencebot.pos.brochures;

import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/** Brochure / catalog files of the current store (from the request's tenant) and their public page. */
public interface BrochureFacade {

    /** Files in display order. */
    List<BrochureFileDto> list();

    /**
     * Stores a PDF or image under {@code brochure/tienda-{storeId}/}. Fails when the store already has the
     * maximum number of files. A blank title falls back to the file name.
     */
    BrochureFileDto upload(MultipartFile file, String title);

    /** Sets the display order; {@code ids} must be exactly the store's file ids. */
    List<BrochureFileDto> reorder(List<Long> ids);

    /** Deletes the file and, once that is committed, its object in R2. */
    void delete(Long id);

    /** The code of the public page; created the first time it is asked for. */
    BrochureLinkDto getLink();

    /** Replaces the code: the previous address stops working. */
    BrochureLinkDto regenerateLink();

    /** Public page by code. Throws {@code EntityNotFoundException} for an unknown code or a store that is not active. */
    PublicBrochureDto getPublic(String code);
}
