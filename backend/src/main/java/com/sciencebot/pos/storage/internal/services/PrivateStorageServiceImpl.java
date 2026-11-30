package com.sciencebot.pos.storage.internal.services;

import com.sciencebot.pos.storage.PrivateStorageFacade;
import com.sciencebot.pos.storage.internal.config.R2StorageProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

@Service
class PrivateStorageServiceImpl implements PrivateStorageFacade {

    private static final Logger log = LoggerFactory.getLogger(PrivateStorageServiceImpl.class);
    private static final String ROOT = "private/";
    private static final Map<String, String> EXTENSIONS = Map.of(
            "image/jpeg", ".jpg", "image/png", ".png", "image/webp", ".webp");

    private final S3Client s3Client;
    private final R2StorageProperties properties;

    PrivateStorageServiceImpl(S3Client s3Client, R2StorageProperties properties) {
        this.s3Client = s3Client;
        this.properties = properties;
    }

    @Override
    public boolean isAvailable() {
        return properties.hasPrivateBucket();
    }

    @Override
    public String store(byte[] data, String contentType, String folder) {
        requireAvailable();
        String extension = contentType == null ? null : EXTENSIONS.get(contentType);
        if (data == null || data.length == 0 || extension == null) {
            throw new IllegalArgumentException("Solo se pueden guardar imágenes JPG, PNG o WebP");
        }
        if (folder == null || !folder.matches("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*")) {
            throw new IllegalArgumentException("Carpeta de destino inválida");
        }
        String key = ROOT + folder + "/" + UUID.randomUUID() + extension;
        call("guardar", () -> s3Client.putObject(PutObjectRequest.builder()
                        .bucket(properties.getPrivateBucketName())
                        .key(key)
                        .contentType(contentType)
                        .contentLength((long) data.length)
                        .build(),
                RequestBody.fromBytes(data)));
        return key;
    }

    @Override
    public byte[] load(String key) {
        requireAvailable();
        requirePrivateKey(key);
        return call("leer", () -> s3Client.getObjectAsBytes(GetObjectRequest.builder()
                .bucket(properties.getPrivateBucketName())
                .key(key)
                .build()).asByteArray());
    }

    @Override
    public void delete(String key) {
        requireAvailable();
        requirePrivateKey(key);
        call("eliminar", () -> s3Client.deleteObject(DeleteObjectRequest.builder()
                .bucket(properties.getPrivateBucketName())
                .key(key)
                .build()));
    }

    private void requireAvailable() {
        if (!isAvailable()) {
            throw new IllegalStateException("El almacenamiento privado de archivos no está configurado");
        }
    }

    private static void requirePrivateKey(String key) {
        if (key == null || !key.startsWith(ROOT) || key.contains("..")) {
            throw new IllegalArgumentException("Clave de archivo inválida");
        }
    }

    /** The provider message can name buckets or accounts: it goes to the log by type only. */
    private static <T> T call(String action, Supplier<T> operation) {
        try {
            return operation.get();
        } catch (RuntimeException failure) {
            log.error("Private storage failed ({}): {}", action, failure.getClass().getName());
            throw new IllegalStateException("No se pudo " + action + " el archivo en el almacenamiento privado");
        }
    }
}
