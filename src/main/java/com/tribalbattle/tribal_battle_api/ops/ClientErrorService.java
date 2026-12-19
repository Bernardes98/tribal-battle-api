package com.tribalbattle.tribal_battle_api.ops;

import com.tribalbattle.tribal_battle_api.game.service.GameException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/** Keeps the errors players' browsers report, grouped so a bug shows up once with a count. */
@Service
@RequiredArgsConstructor
public class ClientErrorService {

    /** Past this many kinds of error, new kinds are dropped (old ones still count): a flood cannot fill the disk. */
    static final long MAX_KINDS = 2000;
    private static final Set<String> KINDS = Set.of("error", "rejection", "react", "chunk");
    private static final Pattern IDS = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|\\b\\d{2,}\\b");
    private static final Pattern ASSET_HASH = Pattern.compile("-[A-Za-z0-9_-]{8}\\.js");
    private static final Pattern LINE_COLUMN = Pattern.compile(":\\d+(:\\d+)?");

    private final ClientErrorRepository repository;
    private final Clock clock;

    public record Report(String message, String stack, String url, String release, String kind) {
    }

    @Transactional
    public void record(Report report, String userAgent, UUID userId) {
        String message = clip(report.message(), 500);
        if (message == null || message.isBlank() || ignored(message, report.stack())) {
            return;
        }
        String kind = report.kind() != null && KINDS.contains(report.kind().toLowerCase(Locale.ROOT))
                ? report.kind().toLowerCase(Locale.ROOT) : "error";
        String stack = clip(report.stack(), 4000);
        String fingerprint = fingerprint(kind, message, stack);
        Instant now = clock.instant();
        ClientError error = repository.findByFingerprint(fingerprint).orElse(null);
        if (error == null) {
            if (repository.count() >= MAX_KINDS) {
                return;
            }
            error = ClientError.builder()
                    .fingerprint(fingerprint)
                    .message(message)
                    .kind(kind)
                    .occurrences(0L)
                    .affectedUsers(0)
                    .firstSeen(now)
                    .build();
        }
        if (userId != null && !userId.equals(error.getLastUserId())) {
            // Counts changes of player, a cheap stand-in for "how many people saw it".
            error.setAffectedUsers(error.getAffectedUsers() + 1);
            error.setLastUserId(userId);
        }
        error.setOccurrences(error.getOccurrences() + 1);
        error.setLastSeen(now);
        error.setStack(stack);
        error.setUrl(clip(stripQuery(report.url()), 500));
        error.setUserAgent(clip(userAgent, 300));
        error.setReleaseTag(clip(report.release(), 40));
        error.setResolvedAt(null); // came back after being marked as fixed
        repository.save(error);
    }

    @Transactional(readOnly = true)
    public List<ClientError> list(boolean resolved) {
        PageRequest page = PageRequest.of(0, 200);
        return resolved ? repository.findAllByResolvedAtIsNotNullOrderByLastSeenDesc(page)
                : repository.findAllByResolvedAtIsNullOrderByLastSeenDesc(page);
    }

    @Transactional(readOnly = true)
    public long openCount() {
        return repository.countByResolvedAtIsNull();
    }

    @Transactional
    public ClientError resolve(UUID id) {
        ClientError error = repository.findById(id)
                .orElseThrow(() -> GameException.notFound("CLIENT_ERROR_NOT_FOUND", "Erro não encontrado."));
        error.setResolvedAt(clock.instant());
        return repository.save(error);
    }

    @Transactional
    public int resolveAll() {
        List<ClientError> open = repository.findAllByResolvedAtIsNullOrderByLastSeenDesc(PageRequest.of(0, 10_000));
        Instant now = clock.instant();
        open.forEach(e -> e.setResolvedAt(now));
        repository.saveAll(open);
        return open.size();
    }

    /** Noise every site gets: browser extensions and a harmless layout warning. */
    private static boolean ignored(String message, String stack) {
        String text = (message + " " + (stack == null ? "" : stack)).toLowerCase(Locale.ROOT);
        return text.contains("resizeobserver loop") || text.contains("chrome-extension://") || text.contains("moz-extension://")
                || text.contains("safari-extension://") || text.equals("script error. ");
    }

    /** Same message and same place in the code, whatever the ids, numbers or build hash. */
    static String fingerprint(String kind, String message, String stack) {
        String top = "";
        if (stack != null) {
            top = stack.lines().map(String::trim).filter(l -> l.startsWith("at ") || l.contains("@")).limit(2)
                    .reduce("", (a, b) -> a + "|" + b);
        }
        String normal = kind + "|" + IDS.matcher(message).replaceAll("#") + "|" + IDS.matcher(ASSET_HASH.matcher(LINE_COLUMN.matcher(top).replaceAll("")).replaceAll(".js")).replaceAll("#");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(normal.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String stripQuery(String url) {
        if (url == null) {
            return null;
        }
        int cut = url.indexOf('?');
        return cut < 0 ? url : url.substring(0, cut);
    }

    private static String clip(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
