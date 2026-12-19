package com.tribalbattle.tribal_battle_api.realtime;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Open event streams of the players online, and the events sent to them.
 *
 * <p>An event only says <em>what</em> changed ({@code attack}, {@code report}, {@code chat}...),
 * never the data itself: the page reloads what it needs through the ordinary endpoints, with
 * the ordinary permission checks. Events raised inside a transaction go out after it commits,
 * so the page never reloads before the change is visible.</p>
 */
@Slf4j
@Component
public class RealtimeHub {

    /** A stream lives at most this long; the page opens a new one right away. */
    public static final Duration STREAM_LIFETIME = Duration.ofMinutes(30);
    /** Streams per account; the oldest closes when a new tab opens past this. */
    static final int MAX_STREAMS_PER_USER = 6;

    private record Stream(SseEmitter emitter, UUID userId, Set<UUID> playerIds) {
    }

    private final Map<UUID, List<Stream>> byUser = new ConcurrentHashMap<>();
    /** When each account closed its last open page; kept in memory, so it starts empty after a restart. */
    private final Map<UUID, java.time.Instant> lastSeen = new ConcurrentHashMap<>();

    /** Opens a stream for an account; {@code playerIds} are its players in every world. */
    public SseEmitter open(UUID userId, Set<UUID> playerIds) {
        SseEmitter emitter = new SseEmitter(STREAM_LIFETIME.toMillis());
        Stream stream = new Stream(emitter, userId, Set.copyOf(playerIds));
        List<Stream> streams = byUser.computeIfAbsent(userId, id -> new CopyOnWriteArrayList<>());
        streams.add(stream);
        while (streams.size() > MAX_STREAMS_PER_USER) {
            Stream oldest = streams.remove(0);
            oldest.emitter().complete();
        }
        Runnable drop = () -> remove(stream);
        emitter.onCompletion(drop);
        emitter.onTimeout(drop);
        emitter.onError(error -> drop.run());
        send(stream, "hello", Map.of());
        return emitter;
    }

    /** Whether the account has the game open right now. */
    public boolean isOnline(UUID userId) {
        return userId != null && !byUser.getOrDefault(userId, List.of()).isEmpty();
    }

    /** When the account last had the game open, if known since the server started. */
    public java.time.Instant lastSeen(UUID userId) {
        return userId == null ? null : lastSeen.get(userId);
    }

    /** How many streams are open now (for tests and the admin overview). */
    public int openStreams() {
        return byUser.values().stream().mapToInt(List::size).sum();
    }

    public void toUser(UUID userId, String type, Map<String, ?> data) {
        afterCommit(() -> byUser.getOrDefault(userId, List.of()).forEach(stream -> send(stream, type, data)));
    }

    public void toUsers(Collection<UUID> userIds, String type, Map<String, ?> data) {
        Set<UUID> unique = Set.copyOf(userIds);
        afterCommit(() -> unique.forEach(userId -> byUser.getOrDefault(userId, List.of()).forEach(stream -> send(stream, type, data))));
    }

    /** Sends to whoever plays these players (in any world). */
    public void toPlayers(Collection<UUID> playerIds, String type, Map<String, ?> data) {
        Set<UUID> unique = Set.copyOf(playerIds);
        if (unique.isEmpty()) {
            return;
        }
        afterCommit(() -> byUser.values().forEach(streams -> streams.forEach(stream -> {
            if (stream.playerIds().stream().anyMatch(unique::contains)) {
                send(stream, type, data);
            }
        })));
    }

    public void toPlayer(UUID playerId, String type, Map<String, ?> data) {
        if (playerId != null) {
            toPlayers(List.of(playerId), type, data);
        }
    }

    /** A comment line now and then keeps proxies from closing a quiet stream. */
    @Scheduled(fixedDelayString = "${app.realtime.heartbeat-ms:25000}")
    public void heartbeat() {
        byUser.values().forEach(streams -> streams.forEach(stream -> {
            try {
                stream.emitter().send(SseEmitter.event().comment("ping"));
            } catch (IOException | IllegalStateException exception) {
                remove(stream);
            }
        }));
    }

    private void send(Stream stream, String type, Map<String, ?> data) {
        try {
            stream.emitter().send(SseEmitter.event().name(type).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException exception) {
            log.debug("Realtime stream closed while sending {}", type);
            remove(stream);
        }
    }

    private void remove(Stream stream) {
        List<Stream> streams = byUser.get(stream.userId());
        if (streams != null) {
            streams.remove(stream);
            if (streams.isEmpty()) {
                byUser.remove(stream.userId(), streams);
                lastSeen.put(stream.userId(), java.time.Instant.now());
            }
        }
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
