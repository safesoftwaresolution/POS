package com.sciencebot.pos.storage.internal.services;

import com.sciencebot.pos.storage.internal.config.R2StorageProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PrivateStorageServiceImplTest {

    private final S3Client s3 = mock(S3Client.class);

    @Test
    void storesInThePrivateBucketUnderAServerGeneratedKey() {
        var key = service("secret-docs").store(new byte[] {1}, "image/jpeg", "purchase-invoices/store-7");

        var request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(request.capture(), any(RequestBody.class));
        assertThat(request.getValue().bucket()).isEqualTo("secret-docs");
        assertThat(request.getValue().key()).isEqualTo(key)
                .matches("private/purchase-invoices/store-7/[0-9a-f-]{36}\\.jpg");
    }

    @Test
    void isUnavailableWithoutASeparateBucket() {
        for (String bucket : new String[] {"", "  ", "public-bucket"}) {
            var service = service(bucket);

            assertThat(service.isAvailable()).isFalse();
            assertThatThrownBy(() -> service.store(new byte[] {1}, "image/png", "x"))
                    .isInstanceOf(IllegalStateException.class);
        }
        verifyNoInteractions(s3);
    }

    @Test
    void rejectsOtherContentTypesAndUnsafeFolders() {
        var service = service("secret-docs");

        assertThatThrownBy(() -> service.store(new byte[] {1}, "text/html", "x"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.store(new byte[] {1}, "image/png", "../x"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(s3);
    }

    @Test
    void readsAndDeletesOnlyPrivateKeys() {
        var service = service("secret-docs");
        when(s3.getObjectAsBytes(any(GetObjectRequest.class))).thenReturn(
                ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), new byte[] {4, 2}));

        assertThat(service.load("private/x/a.jpg")).containsExactly(4, 2);
        service.delete("private/x/a.jpg");
        var deleted = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3).deleteObject(deleted.capture());
        assertThat(deleted.getValue().bucket()).isEqualTo("secret-docs");

        for (String key : new String[] {null, "products/a.jpg", "private/../products/a.jpg"}) {
            assertThatThrownBy(() -> service.load(key)).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> service.delete(key)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void doesNotLeakProviderMessages() {
        when(s3.getObjectAsBytes(any(GetObjectRequest.class))).thenThrow(new RuntimeException("bucket secret-docs"));

        assertThatThrownBy(() -> service("secret-docs").load("private/x/a.jpg"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("secret-docs");
    }

    private PrivateStorageServiceImpl service(String privateBucket) {
        var properties = new R2StorageProperties();
        properties.setAccountId("account");
        properties.setAccessKeyId("key");
        properties.setSecretAccessKey("secret");
        properties.setBucketName("public-bucket");
        properties.setPrivateBucketName(privateBucket);
        return new PrivateStorageServiceImpl(s3, properties);
    }
}
