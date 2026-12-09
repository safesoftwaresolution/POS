package com.sciencebot.pos.products.internal.services;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Open stock streams (server-sent events), grouped by store: an event only reaches screens of the store it belongs to.
 * Holds no thread per connection (the emitter is asynchronous) and never blocks the sale that produced the event.
 */
@Component
public class StockStreamRegistry {

    private static final Logger log = LoggerFactory.getLogger(StockStreamRegistry.class);

    /** Per store: a shop with more open screens than this is almost certainly leaking connections. */
    static final int MAX_STREAMS_PER_STORE = 100;
    private static final long STREAM_TIMEOUT_MS = 30 * 60 * 1000L;

    private final ConcurrentHashMap<Long, Set<SseEmitter>> byStore = new ConcurrentHashMap<>();

    /** Registers the emitter for a store; returns false (and registers nothing) when the store is at its limit. */
    public boolean register(Long storeId, SseEmitter emitter) {
        Set<SseEmitter> emitters = byStore.computeIfAbsent(storeId, id -> new CopyOnWriteArraySet<>());
        if (emitters.size() >= MAX_STREAMS_PER_STORE) {
            return false;
        }
        emitters.add(emitter);
        Runnable remove = () -> emitters.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
        return true;
    }

    /** Opens a stream for the store; the browser reconnects by itself when the timeout closes it. */
    public SseEmitter open(Long storeId) {
        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        if (!register(storeId, emitter)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Demasiadas pantallas conectadas en este local");
        }
        try {
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException | IllegalStateException e) {
            emitter.completeWithError(e);
        }
        return emitter;
    }

    public void publish(Long storeId, Long productId, int quantityAvailable) {
        send(storeId, SseEmitter.event().name("stock")
                .data("{\"productId\":" + productId + ",\"quantityAvailable\":" + quantityAvailable + "}"));
    }

    /** Keeps proxies from closing an idle connection; a dead client is dropped here too. */
    @Scheduled(fixedDelay = 25_000)
    void heartbeat() {
        byStore.keySet().forEach(storeId -> send(storeId, SseEmitter.event().comment("keep-alive")));
    }

    int openStreams(Long storeId) {
        return byStore.getOrDefault(storeId, Set.of()).size();
    }

    private void send(Long storeId, SseEmitter.SseEventBuilder event) {
        Set<SseEmitter> emitters = byStore.get(storeId);
        if (emitters == null) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(event);
            } catch (IOException | IllegalStateException e) {
                emitters.remove(emitter);
                log.debug("Stock stream dropped: {}", e.getMessage());
            }
        }
    }
}
