package com.sciencebot.pos.config;

import com.sciencebot.pos.config.http.OutboundHttp;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutboundHttpTimeoutTest {

    @Test
    void theClientWithoutRedirectsHonoursItsReadTimeout() throws IOException {
        var server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        try {
            var client = OutboundHttp.noRedirectsRestClient(Duration.ofMillis(300));
            String url = "http://localhost:" + server.getAddress().getPort() + "/slow";

            assertThatThrownBy(() -> client.get().uri(url).retrieve().toBodilessEntity())
                    .hasStackTraceContaining("timed out");
        } finally {
            server.stop(0);
        }
    }
}
