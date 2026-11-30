package com.sciencebot.pos.stores.internal.services;

import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** Names and types of KYC files, shared by upload, download, purge and relocation. */
final class StoreDocumentFiles {

    /** Folder of KYC files, both in the legacy public bucket and under the private root. */
    static final String FOLDER = "documentos";

    /** Public prefix of the first uploads, one folder per store: stores/{id}/documents/. */
    static final String OLD_ROOT = "stores/";

    private static final Pattern PUBLIC_KEY = Pattern.compile("(?:" + FOLDER + "|stores/\\d+/documents)/.+");

    private static final Map<String, String> CONTENT_TYPES = Map.of(
            ".jpg", "image/jpeg", ".jpeg", "image/jpeg", ".png", "image/png", ".webp", "image/webp",
            ".gif", "image/gif", ".pdf", "application/pdf");

    private StoreDocumentFiles() {
    }

    /** Content type of an upload, required to be an allowed one that matches the file extension. */
    static String contentTypeOf(MultipartFile file) {
        String declared = file.getContentType() == null ? ""
                : file.getContentType().toLowerCase(Locale.ROOT).split(";")[0].trim();
        String contentType = "image/jpg".equals(declared) ? "image/jpeg" : declared;
        String name = file.getOriginalFilename();
        if (name == null || !contentType.equals(CONTENT_TYPES.get(extensionOf(name)))) {
            throw new IllegalArgumentException("Tipo de archivo no permitido. Formatos válidos: jpg, png, webp, gif, pdf");
        }
        return contentType;
    }

    static String extensionOf(String key) {
        int dot = key.lastIndexOf('.');
        return dot < 0 ? "" : key.substring(dot).toLowerCase(Locale.ROOT);
    }

    static String contentTypeOfKey(String key) {
        return CONTENT_TYPES.getOrDefault(extensionOf(key), "application/octet-stream");
    }

    static boolean isPublicDocumentKey(String key) {
        return key != null && PUBLIC_KEY.matcher(key).matches();
    }

    /** Public bucket key of a legacy document URL, if its path is one of the KYC folders. */
    static Optional<String> publicKeyOf(String url) {
        if (url == null) {
            return Optional.empty();
        }
        for (int slash = url.indexOf('/'); slash >= 0; slash = url.indexOf('/', slash + 1)) {
            String candidate = url.substring(slash + 1);
            if (isPublicDocumentKey(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }
}
