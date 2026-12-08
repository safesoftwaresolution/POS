package com.sciencebot.pos.config.http;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Collections;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Large JSON answers leave gzip-compressed when the client accepts it (mobile data). The test classpath shadows
 * the main {@code application.properties}, so the real {@code server.compression.*} values are read from the main file.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ResponseCompressionTest {

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void mainCompressionSettings(DynamicPropertyRegistry registry) throws Exception {
        for (URL url : Collections.list(ResponseCompressionTest.class.getClassLoader().getResources("application.properties"))) {
            if (url.toString().contains("test-classes")) continue;
            Properties main = new Properties();
            try (InputStream in = url.openStream()) {
                main.load(in);
            }
            main.stringPropertyNames().stream()
                    .filter(key -> key.startsWith("server.compression"))
                    .forEach(key -> registry.add(key, () -> main.getProperty(key)));
        }
    }

    @Test
    void largeJsonIsGzipped() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs"))
                .header("Accept-Encoding", "gzip")
                .GET().build();

        HttpResponse<byte[]> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());

        assertEquals(200, response.statusCode());
        assertEquals("gzip", response.headers().firstValue("Content-Encoding").orElse("none"));
    }
}
