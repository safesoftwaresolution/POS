package com.sciencebot.pos.storage.internal.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "cloudflare.r2")
public class R2StorageProperties {

    private String accountId = "";
    private String accessKeyId = "";
    private String secretAccessKey = "";
    private String bucketName = "pos-storage";
    private String publicUrl = "";
    /** Bucket sin URL pública para archivos que solo se sirven a través del backend. */
    private String privateBucketName = "";

    public String getAccountId() {
        return accountId;
    }

    public void setAccountId(String accountId) {
        this.accountId = accountId;
    }

    public String getAccessKeyId() {
        return accessKeyId;
    }

    public void setAccessKeyId(String accessKeyId) {
        this.accessKeyId = accessKeyId;
    }

    public String getSecretAccessKey() {
        return secretAccessKey;
    }

    public void setSecretAccessKey(String secretAccessKey) {
        this.secretAccessKey = secretAccessKey;
    }

    public String getBucketName() {
        return bucketName;
    }

    public void setBucketName(String bucketName) {
        this.bucketName = bucketName;
    }

    public String getPrivateBucketName() {
        return privateBucketName;
    }

    public void setPrivateBucketName(String privateBucketName) {
        this.privateBucketName = privateBucketName;
    }

    /** Hay credenciales y un bucket privado distinto del público: usar el mismo expondría los archivos. */
    public boolean hasPrivateBucket() {
        return isConfigured() && privateBucketName != null && !privateBucketName.isBlank()
                && !privateBucketName.trim().equalsIgnoreCase(bucketName.trim());
    }

    public String getPublicUrl() {
        return publicUrl;
    }

    public void setPublicUrl(String publicUrl) {
        this.publicUrl = publicUrl;
    }

    /**
     * Hay una URL publica real para armar los enlaces de los archivos. Vacia o con el valor de ejemplo
     * (pub-example.r2.dev) los archivos se subirian al bucket pero su enlace guardado no abriria nunca.
     */
    public boolean hasPublicUrl() {
        return publicUrl != null && !publicUrl.isBlank() && !publicUrl.contains("pub-example");
    }

    public boolean isConfigured() {
        return accountId != null && !accountId.isBlank()
                && accessKeyId != null && !accessKeyId.isBlank()
                && secretAccessKey != null && !secretAccessKey.isBlank()
                && bucketName != null && !bucketName.isBlank();
    }
}
