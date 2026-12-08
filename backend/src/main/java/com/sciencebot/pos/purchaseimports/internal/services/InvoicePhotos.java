package com.sciencebot.pos.purchaseimports.internal.services;

import com.sciencebot.pos.purchaseimports.InvoicePhoto;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/** Limits, real type detection and fingerprints of invoice photos. */
final class InvoicePhotos {
    static final int MAX_PHOTOS = 4;
    static final int MAX_PHOTO_BYTES = 5 * 1024 * 1024;
    /** Stays under the 10 MB multipart request limit of the application. */
    static final int MAX_TOTAL_BYTES = 9 * 1024 * 1024;

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
    private static final byte[] RIFF = {'R', 'I', 'F', 'F'};
    private static final byte[] WEBP = {'W', 'E', 'B', 'P'};

    private InvoicePhotos() {
    }

    static List<InvoiceReader.Photo> validate(List<InvoicePhoto> photos) {
        if (photos == null || photos.isEmpty()) {
            throw new IllegalArgumentException("Elige al menos una foto de la factura");
        }
        if (photos.size() > MAX_PHOTOS) {
            throw new IllegalArgumentException("Una factura admite hasta " + MAX_PHOTOS + " fotos");
        }
        long total = 0;
        for (InvoicePhoto photo : photos) {
            int size = photo == null || photo.content() == null ? 0 : photo.content().length;
            total += size;
            if (size > MAX_PHOTO_BYTES || total > MAX_TOTAL_BYTES) {
                throw new IllegalArgumentException("Las fotos pesan demasiado: máximo 5 MB cada una y 9 MB en total");
            }
        }
        return photos.stream().map(photo -> {
            byte[] content = photo == null ? null : photo.content();
            return new InvoiceReader.Photo(content, mimeType(content));
        }).toList();
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 no disponible", impossible);
        }
    }

    private static String mimeType(byte[] content) {
        if (startsWith(content, 0, JPEG)) {
            return "image/jpeg";
        }
        if (startsWith(content, 0, PNG)) {
            return "image/png";
        }
        if (startsWith(content, 0, RIFF) && startsWith(content, 8, WEBP)) {
            return "image/webp";
        }
        throw new IllegalArgumentException("Las fotos deben ser JPG, PNG o WebP");
    }

    private static boolean startsWith(byte[] content, int offset, byte[] prefix) {
        return content != null && content.length >= offset + prefix.length
                && Arrays.equals(content, offset, offset + prefix.length, prefix, 0, prefix.length);
    }
}
