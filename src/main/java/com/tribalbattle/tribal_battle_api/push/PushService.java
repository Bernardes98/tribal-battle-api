package com.tribalbattle.tribal_battle_api.push;

import com.tribalbattle.tribal_battle_api.auth.service.DeviceLabel;
import com.tribalbattle.tribal_battle_api.game.service.GameException;
import com.tribalbattle.tribal_battle_api.push.PushDtos.PushDevice;
import com.tribalbattle.tribal_battle_api.push.PushDtos.PushPreferences;
import com.tribalbattle.tribal_battle_api.push.PushDtos.PushStatus;
import com.tribalbattle.tribal_battle_api.push.PushDtos.SubscribeRequest;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * Sends notifications to the phones and browsers players allowed. Messages leave on a
 * background thread after the game action commits, so a slow push service never slows a click.
 */
@Slf4j
@Service
public class PushService {

    /** Push services of Chrome/Android, Firefox, Edge/Windows and Safari/iPhone. */
    private static final String DEFAULT_HOSTS = "fcm.googleapis.com,android.googleapis.com,updates.push.services.mozilla.com,"
            + "push.services.mozilla.com,notify.windows.com,push.apple.com";
    private static final int MAX_DEVICES = 10;

    private final PushSubscriptionRepository subscriptions;
    private final PushSettingsRepository settings;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final String subject;
    private final Set<String> allowedHosts;
    private final boolean allowHttp;
    private final ECPrivateKey vapidPrivate;
    private final byte[] vapidPublic;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final ExecutorService sender = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "web-push");
        thread.setDaemon(true);
        return thread;
    });

    public PushService(PushSubscriptionRepository subscriptions, PushSettingsRepository settings, ObjectMapper objectMapper,
                       Clock gameClock,
                       @Value("${app.push.vapid-public-key:}") String publicKey,
                       @Value("${app.push.vapid-private-key:}") String privateKey,
                       @Value("${app.push.subject:mailto:admin@tribalbattle.local}") String subject,
                       @Value("${app.push.allowed-hosts:" + DEFAULT_HOSTS + "}") String hosts,
                       @Value("${app.push.allow-http:false}") boolean allowHttp) {
        this.subscriptions = subscriptions;
        this.settings = settings;
        this.objectMapper = objectMapper;
        this.clock = gameClock;
        this.subject = subject;
        this.allowHttp = allowHttp;
        this.allowedHosts = Arrays.stream(hosts.split(",")).map(String::trim).filter(h -> !h.isEmpty())
                .map(h -> h.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        if (publicKey.isBlank() || privateKey.isBlank()) {
            // Fine for development; in production the keys must stay the same, or every phone has to subscribe again.
            KeyPair pair = WebPushCrypto.newKeyPair();
            this.vapidPrivate = (ECPrivateKey) pair.getPrivate();
            this.vapidPublic = WebPushCrypto.rawPublic((ECPublicKey) pair.getPublic());
            log.warn("VAPID_PUBLIC_KEY/VAPID_PRIVATE_KEY not set: using temporary keys. Set these to keep notifications working "
                    + "after a restart: VAPID_PUBLIC_KEY={} VAPID_PRIVATE_KEY={}",
                    WebPushCrypto.b64(vapidPublic), WebPushCrypto.b64(WebPushCrypto.rawPrivate(vapidPrivate)));
        } else {
            this.vapidPrivate = WebPushCrypto.privateKey(WebPushCrypto.unb64(privateKey));
            this.vapidPublic = WebPushCrypto.unb64(publicKey);
            WebPushCrypto.publicKey(vapidPublic); // fail fast on a bad key
        }
    }

    @PreDestroy
    void stop() {
        sender.shutdownNow();
    }

    public String publicKey() {
        return WebPushCrypto.b64(vapidPublic);
    }

    // ------------------------------------------------------------ the player

    @Transactional
    public void subscribe(UUID userId, SubscribeRequest request, String userAgent) {
        URI endpoint = checkEndpoint(request.endpoint());
        byte[] p256dh;
        byte[] auth;
        try {
            p256dh = WebPushCrypto.unb64(request.keys().p256dh());
            auth = WebPushCrypto.unb64(request.keys().auth());
            WebPushCrypto.publicKey(p256dh);
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("PUSH_BAD_KEYS", "As chaves de notificação deste navegador são inválidas.");
        }
        if (auth.length < 16) {
            throw GameException.badRequest("PUSH_BAD_KEYS", "As chaves de notificação deste navegador são inválidas.");
        }
        PushSubscription subscription = subscriptions.findByEndpoint(endpoint.toString()).orElseGet(PushSubscription::new);
        if (subscription.getId() == null) {
            List<PushSubscription> mine = subscriptions.findAllByUserId(userId);
            if (mine.size() >= MAX_DEVICES) {
                // Keep the newest ones: drop the oldest device.
                mine.stream().min((a, b) -> a.getCreatedAt().compareTo(b.getCreatedAt())).ifPresent(subscriptions::delete);
            }
            subscription.setCreatedAt(clock.instant());
        }
        subscription.setUserId(userId);
        subscription.setEndpoint(endpoint.toString());
        subscription.setP256dh(WebPushCrypto.b64(p256dh));
        subscription.setAuthSecret(WebPushCrypto.b64(auth));
        subscription.setDeviceLabel(DeviceLabel.of(userAgent));
        subscriptions.save(subscription);
    }

    @Transactional
    public void unsubscribe(UUID userId, String endpoint) {
        subscriptions.deleteByUserIdAndEndpoint(userId, endpoint);
    }

    @Transactional(readOnly = true)
    public PushStatus status(UUID userId) {
        PushSettings s = settingsOf(userId);
        List<PushDevice> devices = subscriptions.findAllByUserId(userId).stream()
                .map(d -> new PushDevice(d.getEndpoint().substring(Math.max(0, d.getEndpoint().length() - 16)), d.getDeviceLabel(),
                        d.getCreatedAt(), d.getLastSuccessAt()))
                .toList();
        return new PushStatus(new PushPreferences(s.getAttacks(), s.getBuilds(), s.getRecruits(), s.getMessages(), s.getSupport()), devices);
    }

    @Transactional
    public PushStatus savePreferences(UUID userId, PushPreferences preferences) {
        PushSettings s = settingsOf(userId);
        s.setAttacks(preferences.attacks());
        s.setBuilds(preferences.builds());
        s.setRecruits(preferences.recruits());
        s.setMessages(preferences.messages());
        s.setSupport(preferences.support());
        settings.save(s);
        return status(userId);
    }

    private PushSettings settingsOf(UUID userId) {
        return settings.findById(userId).orElseGet(() -> PushSettings.builder().userId(userId).build());
    }

    // --------------------------------------------------------------- sending

    /** Sends to one player once the current transaction commits (at once outside a transaction). */
    public void notify(UUID userId, PushKind kind, String title, String body, String url) {
        notifyAll(userId == null ? List.of() : List.of(userId), kind, title, body, url);
    }

    public void notifyAll(Collection<UUID> userIds, PushKind kind, String title, String body, String url) {
        if (userIds.isEmpty()) {
            return;
        }
        List<UUID> targets = List.copyOf(userIds);
        Runnable task = () -> sender.execute(() -> {
            for (UUID userId : targets) {
                try {
                    deliver(userId, kind, title, body, url);
                } catch (RuntimeException exception) {
                    log.warn("Push to {} failed", userId, exception);
                }
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /** Sends right away on this thread. Returns how many devices accepted the message. */
    public int deliver(UUID userId, PushKind kind, String title, String body, String url) {
        if (!settingsOf(userId).wants(kind)) {
            return 0;
        }
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", title);
        payload.put("body", body);
        payload.put("url", url == null ? "/" : url);
        payload.put("kind", kind.name());
        payload.put("tag", kind.name().toLowerCase(Locale.ROOT) + (url == null ? "" : ":" + url));
        byte[] message = objectMapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8);
        int delivered = 0;
        for (PushSubscription subscription : subscriptions.findAllByUserId(userId)) {
            if (send(subscription, message, kind == PushKind.ATTACK ? "high" : "normal")) {
                delivered++;
            }
        }
        return delivered;
    }

    private boolean send(PushSubscription subscription, byte[] message, String urgency) {
        try {
            URI endpoint = URI.create(subscription.getEndpoint());
            byte[] body = WebPushCrypto.encrypt(message, WebPushCrypto.unb64(subscription.getP256dh()), WebPushCrypto.unb64(subscription.getAuthSecret()));
            String audience = endpoint.getScheme() + "://" + endpoint.getHost() + (endpoint.getPort() > 0 ? ":" + endpoint.getPort() : "");
            long expires = clock.instant().plus(Duration.ofHours(12)).getEpochSecond();
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(15))
                    .header("Content-Encoding", "aes128gcm")
                    .header("Content-Type", "application/octet-stream")
                    .header("TTL", "86400")
                    .header("Urgency", urgency)
                    .header("Authorization", WebPushCrypto.vapidHeader(audience, subject, vapidPrivate, vapidPublic, expires))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 404 || status == 410) {
                // The player removed the permission or reinstalled: forget this device.
                subscriptions.findById(subscription.getId()).ifPresent(subscriptions::delete);
                return false;
            }
            if (status / 100 != 2) {
                log.info("Push service answered {} for {}: {}", status, audience, response.body());
                return false;
            }
            subscriptions.findById(subscription.getId()).ifPresent(s -> {
                s.setLastSuccessAt(clock.instant());
                subscriptions.save(s);
            });
            return true;
        } catch (java.io.IOException exception) {
            log.info("Push service unreachable: {}", exception.getMessage());
            return false;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** Only the browsers' own push services: the server never posts to an address a player made up. */
    private URI checkEndpoint(String raw) {
        URI uri;
        try {
            uri = URI.create(raw.trim());
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("PUSH_BAD_ENDPOINT", "Endereço de notificação inválido.");
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        boolean schemeOk = "https".equals(uri.getScheme()) || (allowHttp && "http".equals(uri.getScheme()));
        boolean hostOk = allowedHosts.stream().anyMatch(allowed -> host.equals(allowed) || host.endsWith("." + allowed));
        if (!schemeOk || !hostOk || uri.getUserInfo() != null) {
            throw GameException.badRequest("PUSH_BAD_ENDPOINT", "Este navegador usa um serviço de notificação desconhecido.");
        }
        return uri;
    }
}
