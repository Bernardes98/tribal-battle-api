package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.entity.AppUserTrace;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.repository.AppUserTraceRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSitterRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps one person to one account per world.
 * <p>
 * Every account leaves traces of the devices (a random id the browser keeps, sent as
 * {@code X-Device-Id}) and networks it plays from, stored only as salted hashes. Two
 * accounts are <em>linked</em> when they share a device, shared a network in the last days,
 * or one sits the other. Then:
 * <ul>
 *     <li>a second account of the same device cannot join a world the first one plays;</li>
 *     <li>linked accounts cannot send each other resources, trade, support or attack.</li>
 * </ul>
 * Nothing here tells a player which account theirs is linked to.
 */
@Component
public class AccountLinks {

    public static final String DEVICE_HEADER = "X-Device-Id";

    private final AppUserTraceRepository traceRepository;
    private final GamePlayerRepository playerRepository;
    private final GameSitterRepository sitterRepository;
    private final Clock clock;
    private final String salt;
    private final Duration networkWindow;
    private final boolean trustForwardedFor;

    public AccountLinks(AppUserTraceRepository traceRepository,
                        GamePlayerRepository playerRepository,
                        GameSitterRepository sitterRepository,
                        Clock gameClock,
                        @Value("${app.multi-account.salt:tribal-battle-traces}") String salt,
                        @Value("${app.multi-account.network-days:7}") int networkDays,
                        @Value("${app.http.trust-forwarded-for:false}") boolean trustForwardedFor) {
        this.traceRepository = traceRepository;
        this.playerRepository = playerRepository;
        this.sitterRepository = sitterRepository;
        this.clock = gameClock;
        this.salt = salt;
        this.networkWindow = Duration.ofDays(networkDays);
        this.trustForwardedFor = trustForwardedFor;
    }

    // ------------------------------------------------------------- traces

    /** Hash of the device id the request carries, or null. */
    public String deviceHash(HttpServletRequest request) {
        String raw = request.getHeader(DEVICE_HEADER);
        if (raw == null || raw.isBlank() || raw.length() > 100) {
            return null;
        }
        return hash("device:" + raw.trim());
    }

    /** Hash of the client's network address, or null for the machine itself (local play and tests). */
    public String networkHash(HttpServletRequest request) {
        String ip = clientIp(request);
        if (ip == null || ip.isBlank() || ip.startsWith("127.") || ip.equals("::1") || ip.equals("0:0:0:0:0:0:0:1")) {
            return null;
        }
        return hash("ip:" + ip);
    }

    /** Writes (or refreshes) the traces of this request for the user. */
    public void record(UUID userId, String deviceHash, String networkHash) {
        Instant now = clock.instant();
        if (deviceHash != null) {
            upsert(userId, AppUserTrace.Kind.DEVICE, deviceHash, now);
        }
        if (networkHash != null) {
            upsert(userId, AppUserTrace.Kind.IP, networkHash, now);
        }
    }

    private void upsert(UUID userId, AppUserTrace.Kind kind, String hash, Instant now) {
        try {
            AppUserTrace trace = traceRepository.findByUserIdAndKindAndValueHash(userId, kind, hash)
                    .orElseGet(() -> AppUserTrace.builder().userId(userId).kind(kind).valueHash(hash).firstSeen(now).build());
            trace.setLastSeen(now);
            traceRepository.save(trace);
        } catch (DataIntegrityViolationException raced) {
            // Two requests wrote the same trace at once: one row is enough.
        }
    }

    // ------------------------------------------------------------- rules

    /** Refuses a second account of the same device in a world. */
    public void requireSingleAccount(AppUser user, UUID worldId) {
        HttpServletRequest request = currentRequest();
        String device = request == null ? null : deviceHash(request);
        if (device == null) {
            return;
        }
        List<UUID> others = traceRepository.usersOfDevice(device).stream()
                .filter(id -> !id.equals(user.getId()))
                .toList();
        if (!others.isEmpty() && playerRepository.existsByWorldIdAndUserIdIn(worldId, others)) {
            throw GameException.conflict("MULTI_ACCOUNT",
                    "Outra conta já joga este mundo a partir deste aparelho. Cada pessoa pode ter só uma conta por mundo. "
                            + "Para cuidar da conta de um amigo, use o substituto de conta.");
        }
    }

    /**
     * Refuses resources, trades, support and attacks between linked accounts.
     *
     * @param what what was tried, for the message ("enviar recursos para", "apoiar"…)
     */
    public void requireNotLinked(GamePlayer from, GamePlayer to, String what) {
        if (from == null || to == null || from.getId().equals(to.getId())) {
            return;
        }
        if (linked(from, to)) {
            throw GameException.conflict("MULTI_ACCOUNT_LINKED",
                    "Não é possível " + what + " " + to.getName() + ": as duas contas parecem ser jogadas pela mesma pessoa "
                            + "(mesmo aparelho ou mesma rede) ou uma substitui a outra. Contas ligadas não podem trocar recursos, "
                            + "negociar, apoiar nem atacar umas às outras.");
        }
    }

    public boolean linked(GamePlayer a, GamePlayer b) {
        if (a.getUserId().equals(b.getUserId())) {
            return true;
        }
        if (sitterRepository.findFirstByOwnerPlayerIdAndSitterPlayerIdAndEndedAtIsNull(a.getId(), b.getId()).isPresent()
                || sitterRepository.findFirstByOwnerPlayerIdAndSitterPlayerIdAndEndedAtIsNull(b.getId(), a.getId()).isPresent()) {
            return true;
        }
        Set<UUID> linkedUsers = new HashSet<>(traceRepository.sameDevice(a.getUserId()));
        linkedUsers.addAll(traceRepository.sameNetwork(a.getUserId(), clock.instant().minus(networkWindow)));
        return linkedUsers.contains(b.getUserId());
    }

    /** Network traces older than this do not link accounts any more. */
    public Instant networkSince() {
        return clock.instant().minus(networkWindow);
    }

    // ------------------------------------------------------------- helpers

    private String clientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (trustForwardedFor && forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private static HttpServletRequest currentRequest() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes servlet
                ? servlet.getRequest() : null;
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest((salt + "|" + value).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
