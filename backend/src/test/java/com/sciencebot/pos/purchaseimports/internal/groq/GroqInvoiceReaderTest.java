package com.sciencebot.pos.purchaseimports.internal.groq;

import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReader;
import com.sciencebot.pos.purchaseimports.internal.ports.InvoiceReaderException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GroqInvoiceReaderTest {

    private static final String ENDPOINT = "https://api.groq.com/openai/v1/chat/completions";
    private static final List<InvoiceReader.Photo> PHOTOS =
            List.of(new InvoiceReader.Photo(new byte[] {1, 2, 3}, "image/jpeg"));

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final GroqInvoiceReader reader = new GroqInvoiceReader(builder.build(), "secret-key", "vision-model");

    @Test
    void sendsThePhotosAsDataUrlsAndReturnsTheModelJson() {
        server.expect(requestTo(ENDPOINT))
                .andExpect(header("Authorization", "Bearer secret-key"))
                .andExpect(jsonPath("$.model").value("vision-model"))
                .andExpect(jsonPath("$.response_format.type").value("json_object"))
                .andExpect(jsonPath("$.messages[1].content[1].image_url.url").value("data:image/jpeg;base64,AQID"))
                .andRespond(withSuccess(completion("stop", "{\\\"isInvoice\\\":true}"), MediaType.APPLICATION_JSON));

        assertThat(reader.read(PHOTOS).path("isInvoice").asBoolean()).isTrue();
        server.verify();
    }

    @Test
    void acceptsAtMostThreePhotosPerRequest() {
        assertThat(reader.maxPhotosPerRequest()).isEqualTo(3);
    }

    @Test
    void hidesProviderErrorBodies() {
        server.expect(requestTo(ENDPOINT))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("secret-key is invalid"));

        assertThatThrownBy(() -> reader.read(PHOTOS))
                .isInstanceOf(InvoiceReaderException.class)
                .hasNoCause()
                .hasMessageNotContaining("secret-key");
    }

    @Test
    void rejectsATruncatedAnswer() {
        server.expect(requestTo(ENDPOINT))
                .andRespond(withSuccess(completion("length", "{}"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> reader.read(PHOTOS)).isInstanceOf(InvoiceReaderException.class);
    }

    @Test
    void rejectsAnAnswerThatIsNotAJsonObject() {
        server.expect(requestTo(ENDPOINT))
                .andRespond(withSuccess(completion("stop", "sorry"), MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> reader.read(PHOTOS)).isInstanceOf(InvoiceReaderException.class);
    }

    @Test
    void failsWithoutCallingTheProviderWhenTheKeyIsMissing() {
        var unconfigured = new GroqInvoiceReader(builder.build(), " ", "vision-model");

        assertThatThrownBy(() -> unconfigured.read(PHOTOS)).isInstanceOf(InvoiceReaderException.class);
        server.verify();
    }

    private static String completion(String finishReason, String escapedContent) {
        return """
                {"choices":[{"finish_reason":"%s","message":{"content":"%s"}}]}
                """.formatted(finishReason, escapedContent);
    }
}
