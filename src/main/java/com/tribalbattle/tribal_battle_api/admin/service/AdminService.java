package com.tribalbattle.tribal_battle_api.admin.service;

import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminOverview;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminReport;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminUser;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminUserPlayer;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminWorld;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.BanRequest;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.CreateWorldRequest;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.LinkGroup;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.LinkedPlayer;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.LinksResponse;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.ReportPlayer;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.ResolveReportRequest;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.WordsResponse;
import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.auth.repository.AppSessionRepository;
import com.tribalbattle.tribal_battle_api.auth.repository.AppUserRepository;
import com.tribalbattle.tribal_battle_api.auth.service.AuthService;
import com.tribalbattle.tribal_battle_api.game.entity.AppUserTrace;
import com.tribalbattle.tribal_battle_api.game.entity.GameAbuseReport;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.entity.ModerationWord;
import com.tribalbattle.tribal_battle_api.game.repository.AppUserTraceRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameAbuseReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameForumPostRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameMessageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeChatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.repository.ModerationWordRepository;
import com.tribalbattle.tribal_battle_api.game.service.AbuseReportService;
import com.tribalbattle.tribal_battle_api.game.service.AccountLinks;
import com.tribalbattle.tribal_battle_api.game.service.FameService;
import com.tribalbattle.tribal_battle_api.game.service.GameException;
import com.tribalbattle.tribal_battle_api.game.service.WordFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * What the people who run the game can do: see linked accounts, ban and unban accounts,
 * open and close worlds, review abuse reports and keep the word filter.
 * Who is an administrator comes from {@code app.admin.emails}.
 */
@Service
@RequiredArgsConstructor
public class AdminService {

    private static final Duration PERMANENT = Duration.ofDays(365L * 100);

    private final AuthService authService;
    private final AppUserRepository userRepository;
    private final AppSessionRepository sessionRepository;
    private final GameWorldRepository worldRepository;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final AppUserTraceRepository traceRepository;
    private final GameAbuseReportRepository reportRepository;
    private final GameMessageRepository messageRepository;
    private final GameTribeChatRepository chatRepository;
    private final GameForumPostRepository postRepository;
    private final ModerationWordRepository wordRepository;
    private final WordFilter wordFilter;
    private final AccountLinks accountLinks;
    private final FameService fame;
    private final Clock gameClock;

    @Value("${app.game.beginner-protection:P3D}")
    private java.time.Duration serverProtection;

    @Value("${app.multi-account.network-days:7}")
    private int networkDays;

    @org.springframework.beans.factory.annotation.Autowired
    private com.tribalbattle.tribal_battle_api.ops.ClientErrorRepository clientErrors;

    public AppUser requireAdmin(String authorizationHeader) {
        AppUser user = authService.requireUser(authService.requireBearerToken(authorizationHeader));
        if (!authService.isAdmin(user)) {
            throw new GameException(HttpStatus.FORBIDDEN, "ADMIN_ONLY", "Só a administração do jogo pode abrir esta página.");
        }
        return user;
    }

    // -------------------------------------------------------------- overview

    @Transactional(readOnly = true)
    public AdminOverview overview(String authorizationHeader) {
        requireAdmin(authorizationHeader);
        return new AdminOverview(userRepository.count(), playerRepository.count(),
                userRepository.countByBannedUntilAfter(Instant.now()),
                reportRepository.countByStatus(GameAbuseReport.Status.OPEN),
                clientErrors.countByResolvedAtIsNull(),
                worldRepository.findAllByOrderByCreatedAtAsc().stream().map(this::toWorld).toList());
    }

    // ----------------------------------------------------------------- users

    @Transactional(readOnly = true)
    public List<AdminUser> users(String authorizationHeader, String query) {
        requireAdmin(authorizationHeader);
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        Map<UUID, AppUser> found = new LinkedHashMap<>();
        userRepository.search("%" + q + "%", PageRequest.of(0, 50)).forEach(u -> found.put(u.getId(), u));
        if (!q.isEmpty()) {
            Set<UUID> byPlayer = playerRepository.findTop50ByNameContainingIgnoreCase(q).stream()
                    .map(GamePlayer::getUserId).collect(Collectors.toSet());
            userRepository.findAllById(byPlayer).forEach(u -> found.putIfAbsent(u.getId(), u));
        }
        return found.values().stream().limit(50).map(this::toUser).toList();
    }

    @Transactional
    public AdminUser ban(String authorizationHeader, UUID userId, BanRequest request) {
        AppUser admin = requireAdmin(authorizationHeader);
        AppUser user = requireUserById(userId);
        ban(admin, user, request == null ? null : request.days(), request == null ? null : request.reason());
        return toUser(user);
    }

    @Transactional
    public AdminUser unban(String authorizationHeader, UUID userId) {
        requireAdmin(authorizationHeader);
        AppUser user = requireUserById(userId);
        user.setBannedUntil(null);
        user.setBanReason(null);
        userRepository.save(user);
        return toUser(user);
    }

    private void ban(AppUser admin, AppUser user, Integer days, String reason) {
        if (user.getId().equals(admin.getId()) || authService.isAdmin(user)) {
            throw GameException.badRequest("ADMIN_BAN_ADMIN", "Administradores não podem ser banidos por aqui.");
        }
        if (days != null && (days < 0 || days > 3650)) {
            throw GameException.badRequest("ADMIN_BAN_DAYS", "Escolha de 1 a 3650 dias, ou 0 para banir de vez.");
        }
        String text = reason == null ? null : reason.trim();
        if (text != null && text.length() > 200) {
            text = text.substring(0, 200);
        }
        Instant now = Instant.now();
        user.setBannedUntil(days == null || days == 0 ? now.plus(PERMANENT) : now.plus(Duration.ofDays(days)));
        user.setBanReason(text == null || text.isEmpty() ? null : text);
        userRepository.save(user);
        // Signs the account out everywhere.
        sessionRepository.deleteByUserId(user.getId());
    }

    // ---------------------------------------------------------------- worlds

    @Transactional
    public AdminWorld createWorld(String authorizationHeader, CreateWorldRequest request) {
        requireAdmin(authorizationHeader);
        String name = request == null || request.name() == null ? "" : request.name().trim();
        if (name.length() < 3 || name.length() > 40) {
            throw GameException.badRequest("ADMIN_WORLD_NAME", "O nome do mundo tem de 3 a 40 caracteres.");
        }
        double speed = request.speed() == null ? 1 : request.speed();
        double unitSpeed = request.unitSpeed() == null ? 1 : request.unitSpeed();
        int size = request.size() == null ? 1000 : request.size();
        if (speed < 0.5 || speed > 20 || unitSpeed < 0.5 || unitSpeed > 20) {
            throw GameException.badRequest("ADMIN_WORLD_SPEED", "As velocidades vão de 0,5 a 20.");
        }
        if (size < 200 || size > 1000) {
            throw GameException.badRequest("ADMIN_WORLD_SIZE", "O tamanho do mapa vai de 200 a 1000.");
        }
        Integer protection = request.beginnerProtectionHours();
        if (protection != null && (protection < 0 || protection > 240)) {
            throw GameException.badRequest("ADMIN_WORLD_PROTECTION", "A proteção de iniciante vai de 0 a 240 horas.");
        }
        Integer seasonDays = request.seasonDays();
        if (seasonDays != null && (seasonDays < com.tribalbattle.tribal_battle_api.game.service.SeasonService.MIN_DAYS
                || seasonDays > com.tribalbattle.tribal_battle_api.game.service.SeasonService.MAX_DAYS)) {
            throw GameException.badRequest("ADMIN_WORLD_SEASON", "Uma temporada dura de 3 a 90 dias.");
        }
        Integer seasonNumber = null;
        Instant seasonEndsAt = null;
        if (seasonDays != null) {
            Integer last = worldRepository.maxSeasonNumber();
            seasonNumber = last == null ? 1 : last + 1;
            seasonEndsAt = gameClock.instant().plus(Duration.ofDays(seasonDays));
        }
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        String slug = (base.isEmpty() ? "mundo" : base.length() > 40 ? base.substring(0, 40) : base)
                + "-" + UUID.randomUUID().toString().substring(0, 6);
        GameWorld world = worldRepository.save(GameWorld.builder()
                .slug(slug).name(name).size(size).speed(speed).unitSpeed(unitSpeed)
                .heroEnabled(!Boolean.FALSE.equals(request.hero()))
                .nightEnabled(!Boolean.FALSE.equals(request.night()))
                .moraleEnabled(!Boolean.FALSE.equals(request.morale()))
                .eventsEnabled(!Boolean.FALSE.equals(request.events()))
                .beginnerProtectionHours(protection)
                .inviteCode(Boolean.TRUE.equals(request.privateWorld()) ? newInviteCode() : null)
                .seasonNumber(seasonNumber)
                .seasonEndsAt(seasonEndsAt)
                .build());
        return toWorld(world);
    }

    /** Gives a private world a new invitation code; the old link stops working. */
    @Transactional
    public AdminWorld newInvite(String authorizationHeader, UUID worldId) {
        requireAdmin(authorizationHeader);
        GameWorld world = worldRepository.findById(worldId)
                .orElseThrow(() -> GameException.notFound("WORLD_NOT_FOUND", "Mundo não encontrado."));
        if (!world.isPrivateWorld()) {
            throw GameException.conflict("WORLD_PUBLIC", "Este mundo é aberto a todos; não tem convite.");
        }
        world.setInviteCode(newInviteCode());
        return toWorld(worldRepository.save(world));
    }

    private String newInviteCode() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        java.security.SecureRandom random = new java.security.SecureRandom();
        String code;
        do {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                out.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            code = out.toString();
        } while (worldRepository.findByInviteCode(code).isPresent());
        return code;
    }

    /** Closes a world for good, without a winner; it goes to the hall of fame as it is. */
    @Transactional
    public AdminWorld endWorld(String authorizationHeader, UUID worldId) {
        requireAdmin(authorizationHeader);
        GameWorld world = worldRepository.findById(worldId)
                .orElseThrow(() -> GameException.notFound("WORLD_NOT_FOUND", "Mundo não encontrado."));
        if (world.isEnded()) {
            throw GameException.conflict("WORLD_ENDED", "Este mundo já terminou.");
        }
        world.setEndedAt(gameClock.instant());
        world.setDominationTribeId(null);
        world.setDominationSince(null);
        worldRepository.save(world);
        fame.record(world);
        return toWorld(world);
    }

    // ----------------------------------------------------------------- links

    @Transactional(readOnly = true)
    public LinksResponse links(String authorizationHeader, UUID worldId) {
        requireAdmin(authorizationHeader);
        GameWorld world = worldRepository.findById(worldId)
                .orElseThrow(() -> GameException.notFound("WORLD_NOT_FOUND", "Mundo não encontrado."));
        Map<UUID, GamePlayer> byUser = playerRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GamePlayer::getUserId, Function.identity(), (a, b) -> a));
        if (byUser.isEmpty()) {
            return new LinksResponse(worldId, world.getName(), networkDays, List.of());
        }
        Instant since = accountLinks.networkSince();
        Map<String, Set<UUID>> usersByTrace = new HashMap<>();
        for (AppUserTrace trace : traceRepository.findAllByUserIdIn(byUser.keySet())) {
            if (trace.getKind() == AppUserTrace.Kind.IP && trace.getLastSeen().isBefore(since)) {
                continue;
            }
            usersByTrace.computeIfAbsent(trace.getKind() + ":" + trace.getValueHash(), k -> new TreeSet<>()).add(trace.getUserId());
        }
        Map<Set<UUID>, Set<String>> groups = new LinkedHashMap<>();
        usersByTrace.forEach((key, users) -> {
            if (users.size() > 1) {
                groups.computeIfAbsent(users, k -> new LinkedHashSet<>())
                        .add(key.startsWith("DEVICE") ? "Mesmo aparelho" : "Mesma rede");
            }
        });
        Map<UUID, Long> points = points(worldId);
        Map<UUID, AppUser> users = new HashMap<>();
        userRepository.findAllById(byUser.keySet()).forEach(u -> users.put(u.getId(), u));
        List<LinkGroup> result = new ArrayList<>();
        groups.forEach((members, reasons) -> {
            List<LinkedPlayer> players = members.stream()
                    .map(userId -> {
                        GamePlayer p = byUser.get(userId);
                        AppUser u = users.get(userId);
                        return new LinkedPlayer(p.getId(), p.getName(), userId, u == null ? null : u.getEmail(),
                                u == null ? null : u.getDisplayName(), points.getOrDefault(p.getId(), 0L),
                                u == null ? null : u.getBannedUntil());
                    })
                    .sorted(Comparator.comparingLong(LinkedPlayer::points).reversed())
                    .toList();
            result.add(new LinkGroup(List.copyOf(reasons), players));
        });
        result.sort(Comparator.comparingInt((LinkGroup g) -> g.players().size()).reversed()
                .thenComparing(g -> g.reasons().contains("Mesmo aparelho") ? 0 : 1));
        return new LinksResponse(worldId, world.getName(), networkDays, result);
    }

    // --------------------------------------------------------------- reports

    @Transactional(readOnly = true)
    public List<AdminReport> reports(String authorizationHeader, String status) {
        requireAdmin(authorizationHeader);
        List<GameAbuseReport> rows = "CLOSED".equalsIgnoreCase(status)
                ? reportRepository.findTop100ByStatusNotOrderByResolvedAtDesc(GameAbuseReport.Status.OPEN)
                : reportRepository.findTop100ByStatusOrderByCreatedAtAsc(GameAbuseReport.Status.OPEN);
        Map<UUID, String> worldNames = new HashMap<>();
        return rows.stream().map(r -> toReport(r, worldNames)).toList();
    }

    @Transactional
    public AdminReport resolve(String authorizationHeader, UUID reportId, ResolveReportRequest request) {
        AppUser admin = requireAdmin(authorizationHeader);
        GameAbuseReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> GameException.notFound("ABUSE_NOT_FOUND", "Denúncia não encontrada."));
        if (report.getStatus() != GameAbuseReport.Status.OPEN) {
            throw GameException.conflict("ABUSE_CLOSED", "Esta denúncia já foi analisada.");
        }
        boolean dismiss = request == null || !"RESOLVE".equalsIgnoreCase(request.action());
        List<String> done = new ArrayList<>();
        if (!dismiss) {
            if (Boolean.TRUE.equals(request.removeContent())) {
                removeContent(report);
                done.add("conteúdo removido");
            }
            if (request.banDays() != null) {
                GamePlayer target = playerRepository.findById(report.getTargetPlayerId()).orElseThrow();
                AppUser user = requireUserById(target.getUserId());
                ban(admin, user, request.banDays(), request.note());
                done.add(request.banDays() == 0 ? "conta banida"
                        : "conta suspensa por " + request.banDays() + (request.banDays() == 1 ? " dia" : " dias"));
            }
        }
        String note = request == null || request.note() == null ? "" : request.note().trim();
        String summary = dismiss ? "Arquivada" : done.isEmpty() ? "Resolvida" : "Resolvida: " + String.join(", ", done);
        if (!note.isEmpty()) {
            summary = summary + ". " + note;
        }
        report.setStatus(dismiss ? GameAbuseReport.Status.DISMISSED : GameAbuseReport.Status.RESOLVED);
        report.setResolution(summary.length() > 300 ? summary.substring(0, 300) : summary);
        report.setResolvedAt(Instant.now());
        return toReport(report, new HashMap<>());
    }

    private void removeContent(GameAbuseReport report) {
        String removed = AbuseReportService.REMOVED;
        switch (report.getKind()) {
            case MESSAGE -> messageRepository.findById(UUID.fromString(report.getContentId())).ifPresent(m -> m.setBody(removed));
            case TRIBE_CHAT -> chatRepository.findById(Long.parseLong(report.getContentId())).ifPresent(l -> l.setBody(removed));
            case FORUM_POST -> postRepository.findById(UUID.fromString(report.getContentId())).ifPresent(p -> p.setBody(removed));
            case PROFILE -> playerRepository.findById(report.getTargetPlayerId()).ifPresent(p -> {
                p.setMotto(null);
                p.setAbout(null);
            });
        }
    }

    // ----------------------------------------------------------------- words

    @Transactional(readOnly = true)
    public WordsResponse words(String authorizationHeader) {
        requireAdmin(authorizationHeader);
        return new WordsResponse(wordFilter.words());
    }

    @Transactional
    public WordsResponse saveWords(String authorizationHeader, List<String> words) {
        requireAdmin(authorizationHeader);
        Set<String> clean = new TreeSet<>();
        if (words != null) {
            for (String word : words) {
                if (word == null) {
                    continue;
                }
                String folded = WordFilter.fold(word.trim());
                if (folded.isEmpty()) {
                    continue;
                }
                if (folded.length() > 40 || folded.chars().anyMatch(Character::isWhitespace)) {
                    throw GameException.badRequest("ADMIN_WORD", "Uma palavra por linha, sem espaços, com até 40 letras: \"" + word.trim() + "\".");
                }
                clean.add(folded);
            }
        }
        if (clean.size() > 500) {
            throw GameException.badRequest("ADMIN_WORDS", "No máximo 500 palavras.");
        }
        wordRepository.deleteAllInBatch();
        Instant now = Instant.now();
        wordRepository.saveAll(clean.stream().map(w -> ModerationWord.builder().word(w).createdAt(now).build()).toList());
        wordRepository.flush();
        wordFilter.reload();
        return new WordsResponse(List.copyOf(clean));
    }

    // --------------------------------------------------------------- helpers

    private AppUser requireUserById(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> GameException.notFound("USER_NOT_FOUND", "Conta não encontrada."));
    }

    private Map<UUID, Long> points(UUID worldId) {
        Map<UUID, Long> points = new HashMap<>();
        villageRepository.playerScores(worldId).forEach(s -> points.put(s.getPlayerId(), s.getPoints()));
        return points;
    }

    private AdminWorld toWorld(GameWorld world) {
        return new AdminWorld(world.getId(), world.getName(), world.getSlug(), world.getSpeed(), world.getUnitSpeed(),
                world.getSize(), playerRepository.countByWorldId(world.getId()), world.getCreatedAt(), world.getEndedAt(),
                world.getWinnerTribeTag(), com.tribalbattle.tribal_battle_api.game.service.GameService.rulesOf(world, serverProtection),
                world.getInviteCode(), world.getSeasonNumber(), world.getSeasonEndsAt());
    }

    private AdminUser toUser(AppUser user) {
        Map<UUID, GameWorld> worlds = new HashMap<>();
        List<GamePlayer> players = playerRepository.findAllByUserId(user.getId());
        long reports = 0;
        List<AdminUserPlayer> rows = new ArrayList<>();
        for (GamePlayer p : players) {
            GameWorld world = worlds.computeIfAbsent(p.getWorldId(), id -> worldRepository.findById(id).orElse(null));
            long pts = villageRepository.playerScores(p.getWorldId()).stream()
                    .filter(s -> s.getPlayerId().equals(p.getId())).mapToLong(s -> s.getPoints()).findFirst().orElse(0);
            rows.add(new AdminUserPlayer(p.getId(), p.getWorldId(), world == null ? "?" : world.getName(), p.getName(), pts,
                    villageRepository.countByPlayerId(p.getId())));
            reports += reportRepository.countByTargetPlayerId(p.getId());
        }
        return new AdminUser(user.getId(), user.getEmail(), user.getDisplayName(), user.getCreatedAt(),
                user.getBannedUntil(), user.getBanReason(), authService.isAdmin(user), reports, rows);
    }

    private ReportPlayer reportPlayer(UUID playerId) {
        GamePlayer p = playerRepository.findById(playerId).orElse(null);
        if (p == null) {
            return new ReportPlayer(playerId, "?", null, null, null, 0);
        }
        AppUser u = userRepository.findById(p.getUserId()).orElse(null);
        return new ReportPlayer(p.getId(), p.getName(), p.getUserId(), u == null ? null : u.getEmail(),
                u == null ? null : u.getBannedUntil(), reportRepository.countByTargetPlayerId(p.getId()));
    }

    private AdminReport toReport(GameAbuseReport r, Map<UUID, String> worldNames) {
        String worldName = worldNames.computeIfAbsent(r.getWorldId(),
                id -> worldRepository.findById(id).map(GameWorld::getName).orElse("?"));
        return new AdminReport(r.getId(), r.getWorldId(), worldName, r.getKind().name(), r.getReason().name(), r.getDetails(),
                r.getExcerpt(), r.getStatus().name(), r.getResolution(), r.getCreatedAt(), r.getResolvedAt(),
                reportPlayer(r.getReporterPlayerId()), reportPlayer(r.getTargetPlayerId()));
    }
}
