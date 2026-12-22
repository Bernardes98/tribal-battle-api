package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.CommandResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.MapResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.MapVillage;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.MovementsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.TribeIncomingResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportBulkResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportListResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ReportSummary;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.SendCommandRequest;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.SupportResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.TravelPreviewResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import com.tribalbattle.tribal_battle_api.game.entity.GameSupport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameCommandRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSupportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import com.tribalbattle.tribal_battle_api.game.rules.WorldRules;
import com.tribalbattle.tribal_battle_api.game.rules.CommandType;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.GameAccess.VillageContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Map, troop movements, support and reports.
 */
@Service
@RequiredArgsConstructor
public class WarService {

    public static final Duration CANCEL_WINDOW = Duration.ofMinutes(10);
    private static final int MAX_MAP_RADIUS = 30;

    private final GameAccess access;
    private final AccountLinks accountLinks;
    private final GameVillageRepository villageRepository;
    private final GamePlayerRepository playerRepository;
    private final GameCommandRepository commandRepository;
    private final GameSupportRepository supportRepository;
    private final GameReportRepository reportRepository;
    private final ObjectMapper objectMapper;
    private final TribeService tribeService;
    private final GameTribeMemberRepository memberRepository;
    private final com.tribalbattle.tribal_battle_api.push.PushService push;
    private final com.tribalbattle.tribal_battle_api.realtime.RealtimeHub realtime;

    // ----------------------------------------------------------------- map

    @Transactional(readOnly = true)
    public MapResponse map(String authorizationHeader, UUID worldId, int x, int y, int radius) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GameWorld world = access.requireWorld(worldId);
        GamePlayer me = access.requirePlayer(user, worldId);
        int r = Math.max(1, Math.min(MAX_MAP_RADIUS, radius));

        List<GameVillage> villages = villageRepository.findAllByWorldIdAndXBetweenAndYBetween(
                worldId, x - r, x + r, y - r, y + r);
        Map<UUID, GamePlayer> players = players(villages);
        Instant now = access.now();
        Map<UUID, TribeService.PlayerAffiliation> affiliations = tribeService.affiliations(me, players.keySet());

        List<MapVillage> result = villages.stream()
                .map(village -> {
                    GamePlayer owner = village.getPlayerId() == null ? null : players.get(village.getPlayerId());
                    String kind = owner == null ? "BARBARIAN" : owner.getId().equals(me.getId()) ? "OWN" : "PLAYER";
                    TribeService.PlayerAffiliation affiliation = owner == null ? null : affiliations.get(owner.getId());
                    return new MapVillage(
                            village.getId(),
                            village.getName(),
                            village.getX(),
                            village.getY(),
                            village.getPoints(),
                            owner == null ? null : owner.getId(),
                            owner == null ? null : owner.getName(),
                            kind,
                            affiliation == null ? null : affiliation.tribeId(),
                            affiliation == null ? null : affiliation.tribeTag(),
                            affiliation == null ? null : affiliation.relation(),
                            owner != null && owner.isProtectedAt(now) ? owner.getProtectedUntil() : null,
                            owner == null ? null : owner.vacationUntil(now)
                    );
                })
                .toList();
        return new MapResponse(x, y, r, world.getSize(), result);
    }

    // ------------------------------------------------------------ commands

    @Transactional(readOnly = true)
    public TravelPreviewResponse preview(String authorizationHeader, UUID villageId, UUID targetId, Map<String, Integer> units) {
        VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameVillage target = villageRepository.findById(targetId).orElseThrow(GameAccess::villageNotFound);
        Map<UnitType, Integer> parsed = parseUnits(units);
        if (parsed.isEmpty()) {
            throw GameException.badRequest("COMMAND_NO_UNITS", "Selecione ao menos uma unidade.");
        }
        double distance = distance(context.village(), target);
        UnitType slowest = parsed.keySet().stream()
                .max((a, b) -> Integer.compare(a.minutesPerField(), b.minutesPerField()))
                .orElseThrow();
        long travelMillis = Math.round(CombatResolver.travelMillis(parsed, distance, context.world().getUnitSpeed())
                * VillageEngine.travelFactor(context.village()));
        boolean barbarianTarget = target.getPlayerId() == null;
        // The origin was just brought up to date in memory; a read-only request does not store it.
        long ownPoints = villageRepository.totalPointsExcept(context.player().getId(), context.village().getId())
                + context.village().getPoints();
        double morale = WorldRules.morale(context.world(),
                ownPoints,
                barbarianTarget ? 0 : villageRepository.totalPoints(target.getPlayerId()),
                barbarianTarget);
        boolean nightArrival = WorldRules.nightFactor(context.world(), context.now().plusMillis(travelMillis), barbarianTarget) > 1;
        return new TravelPreviewResponse(distance, travelMillis, slowest.name(), morale, nightArrival);
    }

    @Transactional
    public CommandResponse send(String authorizationHeader, UUID villageId, SendCommandRequest request) {
        VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(context.world());
        GameVillage origin = context.village();

        CommandType type;
        try {
            type = CommandType.valueOf(request.type().trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            type = null;
        }
        if (type != CommandType.ATTACK && type != CommandType.SUPPORT) {
            throw GameException.badRequest("COMMAND_INVALID_TYPE", "Tipo de comando inválido.");
        }

        GameVillage target = villageRepository.findById(request.targetVillageId())
                .filter(village -> village.getWorldId().equals(origin.getWorldId()))
                .orElseThrow(GameAccess::villageNotFound);
        if (target.getId().equals(origin.getId())) {
            throw GameException.badRequest("COMMAND_SAME_VILLAGE", "Escolha outra aldeia como alvo.");
        }
        if (type == CommandType.SUPPORT && target.getPlayerId() == null) {
            throw GameException.badRequest("COMMAND_SUPPORT_BARBARIAN", "Não é possível apoiar aldeias bárbaras.");
        }

        if (type == CommandType.ATTACK && origin.getPlayerId().equals(target.getPlayerId())) {
            throw GameException.badRequest("COMMAND_OWN_VILLAGE", "Você não pode atacar suas próprias aldeias.");
        }
        if (target.getPlayerId() != null && !target.getPlayerId().equals(origin.getPlayerId())) {
            accountLinks.requireNotLinked(context.player(), playerRepository.findById(target.getPlayerId()).orElseThrow(),
                    type == CommandType.ATTACK ? "atacar" : "apoiar");
        }
        if (type == CommandType.ATTACK && context.player().isOnVacationAt(context.now())) {
            throw GameException.conflict("VACATION_NO_ATTACK", "Você está de férias: ataques ficam bloqueados até a volta.");
        }
        if (type == CommandType.ATTACK && target.getPlayerId() != null) {
            GamePlayer defender = playerRepository.findById(target.getPlayerId()).orElseThrow();
            if (defender.isOnVacationAt(context.now())) {
                throw GameException.conflict("TARGET_ON_VACATION",
                        defender.getName() + " está de férias e não pode ser atacado agora.");
            }
            if (defender.isProtectedAt(context.now())) {
                throw GameException.conflict("TARGET_PROTECTED",
                        defender.getName() + " está sob proteção de iniciante e não pode ser atacado ainda.");
            }
        }

        Map<UnitType, Integer> units = parseUnits(request.units());
        if (units.isEmpty()) {
            throw GameException.badRequest("COMMAND_NO_UNITS", "Selecione ao menos uma unidade.");
        }
        if (units.containsKey(UnitType.EMISSARY) && distance(origin, target) > GameFormulas.EMISSARY_MAX_DISTANCE) {
            throw GameException.conflict(
                    "COMMAND_EMISSARY_TOO_FAR",
                    "Emissários não viajam mais de " + (int) GameFormulas.EMISSARY_MAX_DISTANCE + " campos."
            );
        }
        for (Map.Entry<UnitType, Integer> entry : units.entrySet()) {
            if (origin.unitCount(entry.getKey()) < entry.getValue()) {
                throw GameException.conflict("COMMAND_NOT_ENOUGH_UNITS", "Tropas insuficientes na aldeia.");
            }
        }

        BuildingType trebuchetTarget = null;
        if (request.trebuchetTarget() != null && !request.trebuchetTarget().isBlank()) {
            try {
                trebuchetTarget = BuildingType.valueOf(request.trebuchetTarget().trim().toUpperCase());
            } catch (IllegalArgumentException exception) {
                throw GameException.badRequest("UNKNOWN_BUILDING", "Edifício desconhecido.");
            }
        }

        units.forEach((unit, amount) -> {
            int left = origin.unitCount(unit) - amount;
            if (left == 0) {
                origin.getUnits().remove(unit);
            } else {
                origin.getUnits().put(unit, left);
            }
        });
        origin.setAwayPopulation(origin.getAwayPopulation() + CommandProcessor.population(units));
        villageRepository.save(origin);

        long travel = Math.round(CombatResolver.travelMillis(units, distance(origin, target), context.world().getUnitSpeed())
                * VillageEngine.travelFactor(origin));
        GameCommand command = commandRepository.save(GameCommand.builder()
                .worldId(origin.getWorldId())
                .type(type)
                .originVillageId(origin.getId())
                .sourceVillageId(origin.getId())
                .targetVillageId(target.getId())
                .sentAt(context.now())
                .arrivesAt(context.now().plusMillis(travel))
                .trebuchetTarget(trebuchetTarget)
                .lootWood(0L)
                .lootStone(0L)
                .lootIron(0L)
                .units(units)
                .build());

        if (type == CommandType.ATTACK && target.getPlayerId() != null) {
            realtime.toPlayer(target.getPlayerId(), "attack", Map.of("villageId", target.getId()));
            memberRepository.findById(target.getPlayerId()).ifPresent(member -> realtime.toPlayers(
                    memberRepository.findAllByTribeId(member.getTribeId()).stream()
                            .map(com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember::getPlayerId)
                            .filter(id -> !id.equals(target.getPlayerId())).toList(),
                    "tribe-incoming", Map.of("villageId", target.getId())));
        }
        if (type == CommandType.ATTACK && target.getPlayerId() != null) {
            playerRepository.findById(target.getPlayerId()).ifPresent(defender -> push.notify(defender.getUserId(),
                    com.tribalbattle.tribal_battle_api.push.PushKind.ATTACK,
                    "Ataque chegando!",
                    context.player().getName() + " ataca " + target.getName() + " (" + target.getX() + "|" + target.getY() + "). Chega às "
                            + java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss").withZone(NightAndMorale.ZONE).format(command.getArrivesAt())
                            + " (horário de Brasília).",
                    "/aldeia/" + target.getId() + "/praca"));
        }
        Map<UUID, GameVillage> villages = Map.of(origin.getId(), origin, target.getId(), target);
        if (type == CommandType.ATTACK && target.getPlayerId() != null && context.player().isProtectedAt(context.now())) {
            // Attacking another player gives up the beginner protection for good.
            context.player().setProtectedUntil(null);
            playerRepository.save(context.player());
        }
        return toCommand(command, origin.getId(), villages, players(villages.values()), context.now());
    }

    /** Calls troops back within {@link #CANCEL_WINDOW} of sending. */
    @Transactional
    public CommandResponse cancel(String authorizationHeader, UUID villageId, UUID commandId) {
        VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameCommand command = commandRepository.findById(commandId)
                .filter(candidate -> candidate.getOriginVillageId().equals(villageId))
                .orElseThrow(() -> GameException.notFound("COMMAND_NOT_FOUND", "Comando não encontrado."));
        if (!isCancellable(command, context.now())) {
            throw GameException.conflict("COMMAND_NOT_CANCELLABLE", "Este comando não pode mais ser cancelado.");
        }
        Duration elapsed = Duration.between(command.getSentAt(), context.now());
        command.setType(CommandType.RETURN);
        command.setSourceVillageId(command.getTargetVillageId());
        command.setTargetVillageId(villageId);
        command.setSentAt(context.now());
        command.setArrivesAt(context.now().plus(elapsed));
        commandRepository.save(command);
        return toCommand(command, villageId, villagesOf(List.of(command)), players(villagesOf(List.of(command)).values()), context.now());
    }

    /**
     * Sends stationed support home. Allowed for the owner of the troops and for the host.
     */
    @Transactional
    public MovementsResponse sendSupportHome(String authorizationHeader, UUID villageId, UUID supportId) {
        VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameSupport support = supportRepository.findById(supportId)
                .filter(candidate -> candidate.getOriginVillageId().equals(villageId)
                        || candidate.getHostVillageId().equals(villageId))
                .orElseThrow(() -> GameException.notFound("SUPPORT_NOT_FOUND", "Apoio não encontrado."));

        GameVillage origin = villageRepository.findById(support.getOriginVillageId()).orElseThrow();
        GameVillage host = villageRepository.findById(support.getHostVillageId()).orElseThrow();
        Map<UnitType, Integer> units = new EnumMap<>(support.getUnits());
        long travel = Math.round(CombatResolver.travelMillis(units, distance(origin, host), context.world().getUnitSpeed())
                * VillageEngine.travelFactor(origin));
        commandRepository.save(GameCommand.builder()
                .worldId(support.getWorldId())
                .type(CommandType.RETURN)
                .originVillageId(origin.getId())
                .sourceVillageId(host.getId())
                .targetVillageId(origin.getId())
                .sentAt(context.now())
                .arrivesAt(context.now().plusMillis(travel))
                .lootWood(0L)
                .lootStone(0L)
                .lootIron(0L)
                .units(units)
                .build());
        supportRepository.delete(support);
        supportRepository.flush();
        return movements(context);
    }

    @Transactional(readOnly = true)
    public MovementsResponse movements(String authorizationHeader, UUID villageId) {
        return movements(access.ownVillage(authorizationHeader, villageId));
    }

    private MovementsResponse movements(VillageContext context) {
        UUID villageId = context.village().getId();
        List<GameCommand> commands = commandRepository.findByOriginVillageIdOrTargetVillageIdOrderByArrivesAtAsc(villageId, villageId);
        List<GameSupport> here = supportRepository.findAllByHostVillageId(villageId);
        List<GameSupport> away = supportRepository.findAllByOriginVillageId(villageId);

        Map<UUID, GameVillage> villages = villagesOf(commands);
        Set<UUID> extra = new HashSet<>();
        here.forEach(support -> extra.add(support.getOriginVillageId()));
        away.forEach(support -> extra.add(support.getHostVillageId()));
        extra.add(villageId);
        extra.removeAll(villages.keySet());
        villageRepository.findAllById(extra).forEach(village -> villages.put(village.getId(), village));
        Map<UUID, GamePlayer> players = players(villages.values());

        return new MovementsResponse(
                commands.stream().map(command -> toCommand(command, villageId, villages, players, context.now())).toList(),
                here.stream().map(support -> toSupport(support, villages, players)).toList(),
                away.stream().map(support -> toSupport(support, villages, players)).toList()
        );
    }

    /** Every attack coming at a village of your tribe: who is hit, from where and when. */
    @Transactional(readOnly = true)
    public TribeIncomingResponse tribeIncoming(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        GamePlayer me = access.requirePlayer(user, worldId);
        GameTribeMember member = memberRepository.findById(me.getId()).orElse(null);
        if (member == null) {
            return new TribeIncomingResponse(false, List.of());
        }
        List<UUID> memberIds = memberRepository.findAllByTribeId(member.getTribeId()).stream()
                .map(GameTribeMember::getPlayerId).toList();
        List<UUID> villageIds = villageRepository.findAllByPlayerIdIn(memberIds).stream().map(GameVillage::getId).toList();
        if (villageIds.isEmpty()) {
            return new TribeIncomingResponse(true, List.of());
        }
        List<GameCommand> attacks = commandRepository.findByTargetVillageIdInAndTypeOrderByArrivesAtAsc(
                villageIds, CommandType.ATTACK, PageRequest.of(0, 200));
        Map<UUID, GameVillage> villages = villagesOf(attacks);
        Map<UUID, GamePlayer> players = players(villages.values());
        Instant now = access.now();
        return new TribeIncomingResponse(true, attacks.stream()
                .map(command -> toCommand(command, command.getTargetVillageId(), villages, players, now))
                .toList());
    }

    /**
     * Labels an attack coming at your village or at a village of your tribe.
     * A blank label clears it. The attacker never sees it.
     */
    @Transactional
    public CommandResponse labelIncoming(String authorizationHeader, UUID commandId, String label) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GameCommand command = commandRepository.findById(commandId).orElseThrow(WarService::incomingNotFound);
        if (command.getType() != CommandType.ATTACK) {
            throw incomingNotFound();
        }
        GameVillage target = villageRepository.findById(command.getTargetVillageId()).orElseThrow(WarService::incomingNotFound);
        if (target.getPlayerId() == null) {
            throw incomingNotFound();
        }
        GamePlayer me = access.requirePlayer(user, target.getWorldId());
        if (!me.getId().equals(target.getPlayerId()) && !sameTribe(me.getId(), target.getPlayerId())) {
            throw incomingNotFound();
        }
        String text = label == null ? "" : label.strip().replaceAll("\\s+", " ");
        if (text.length() > LABEL_MAX) {
            throw GameException.badRequest("LABEL_TOO_LONG", "A etiqueta pode ter no máximo " + LABEL_MAX + " caracteres.");
        }
        command.setLabel(text.isEmpty() ? null : text);
        command.setLabelBy(text.isEmpty() ? null : me.getName());
        commandRepository.save(command);
        Map<UUID, GameVillage> villages = villagesOf(List.of(command));
        return toCommand(command, command.getTargetVillageId(), villages, players(villages.values()), access.now());
    }

    public static final int LABEL_MAX = 30;

    private boolean sameTribe(UUID a, UUID b) {
        UUID tribeA = memberRepository.findById(a).map(GameTribeMember::getTribeId).orElse(null);
        return tribeA != null && memberRepository.findById(b).map(GameTribeMember::getTribeId).map(tribeA::equals).orElse(false);
    }

    private static GameException incomingNotFound() {
        return GameException.notFound("INCOMING_NOT_FOUND", "Ataque não encontrado.");
    }

    // ------------------------------------------------------------- reports

    @Transactional(readOnly = true)
    public ReportListResponse reports(String authorizationHeader, UUID worldId) {
        return reports(authorizationHeader, worldId, null, null);
    }

    /** Report kinds behind each filter of the reports screen. */
    public static final Map<String, List<String>> REPORT_FILTERS = Map.of(
            "attack", List.of("ATTACK_WON", "ATTACK_LOST", "SCOUT", "CONQUEST"),
            "defense", List.of("DEFENSE_WON", "DEFENSE_LOST", "VILLAGE_LOST"),
            "support", List.of("SUPPORT_ARRIVED", "SUPPORT_RECEIVED"),
            "trade", List.of("TRADE_RECEIVED", "RESOURCES_RECEIVED"));

    @Transactional(readOnly = true)
    public ReportListResponse reports(String authorizationHeader, UUID worldId, String filter, String search) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GamePlayer player = access.requirePlayer(user, worldId);
        PageRequest page = PageRequest.of(0, REPORT_PAGE);
        String f = filter == null || filter.isBlank() ? "all" : filter.toLowerCase(java.util.Locale.ROOT);
        if (!f.equals("all") && !f.equals("starred") && !f.equals("unread") && !REPORT_FILTERS.containsKey(f)) {
            throw GameException.badRequest("REPORT_BAD_FILTER", "Filtro de relatórios desconhecido.");
        }
        String text = search == null ? "" : search.strip();
        if (text.length() > 60) {
            throw GameException.badRequest("REPORT_SEARCH_TOO_LONG", "Busque por no máximo 60 caracteres.");
        }
        List<GameReport> found = !text.isEmpty() ? searchReports(player.getId(), text, f) : switch (f) {
            case "all" -> reportRepository.findAllByPlayerIdOrderByEventAtDescIdDesc(player.getId(), page);
            case "starred" -> reportRepository.findAllByPlayerIdAndStarredTrueOrderByEventAtDescIdDesc(player.getId(), page);
            case "unread" -> reportRepository.findAllByPlayerIdAndReadAtIsNullOrderByEventAtDescIdDesc(player.getId(), page);
            default -> {
                List<String> kinds = REPORT_FILTERS.get(f);
                if (kinds == null) {
                    throw GameException.badRequest("REPORT_BAD_FILTER", "Filtro de relatórios desconhecido.");
                }
                yield reportRepository.findAllByPlayerIdAndKindInOrderByEventAtDescIdDesc(player.getId(), kinds, page);
            }
        };
        List<ReportSummary> reports = found.stream().map(this::summary).toList();
        return new ReportListResponse(reportRepository.countByPlayerIdAndReadAtIsNull(player.getId()), reports);
    }

    private static final int REPORT_PAGE = 100;

    /** Title search, then the screen's filter on what was found. */
    private List<GameReport> searchReports(UUID playerId, String text, String filter) {
        String escaped = text.toLowerCase(java.util.Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        List<String> kinds = REPORT_FILTERS.get(filter);
        return reportRepository.search(playerId, "%" + escaped + "%", PageRequest.of(0, REPORT_PAGE * 3)).stream()
                .filter(r -> switch (filter) {
                    case "starred" -> r.isStarred();
                    case "unread" -> r.getReadAt() == null;
                    case "all" -> true;
                    default -> kinds.contains(r.getKind());
                })
                .limit(REPORT_PAGE)
                .toList();
    }

    private static final Set<String> ATTACKER_KINDS = Set.of("ATTACK_WON", "ATTACK_LOST", "SCOUT", "CONQUEST");
    private static final Set<String> DEFENDER_KINDS = Set.of("DEFENSE_WON", "DEFENSE_LOST", "VILLAGE_LOST");

    private ReportSummary summary(GameReport report) {
        boolean attacker = ATTACKER_KINDS.contains(report.getKind());
        if (!attacker && !DEFENDER_KINDS.contains(report.getKind())) {
            return new ReportSummary(report.getId(), report.getKind(), report.getTitle(), report.getEventAt(),
                    report.getReadAt() != null, report.isStarred(), null, null, null, null);
        }
        JsonNode body = objectMapper.readTree(report.getPayload());
        Long loot = null;
        Long capacity = null;
        JsonNode haul = body.path("loot");
        if (attacker && body.path("attackerWon").asBoolean(false) && haul.path("capacity").asLong(0) > 0) {
            loot = haul.path("wood").asLong(0) + haul.path("stone").asLong(0) + haul.path("iron").asLong(0);
            capacity = haul.path("capacity").asLong(0);
        }
        return new ReportSummary(report.getId(), report.getKind(), report.getTitle(), report.getEventAt(),
                report.getReadAt() != null, report.isStarred(), result(report.getKind(), body), loot, capacity,
                // Defense reports name the reader's own village, so the game can show it hurt.
                attacker ? null : uuidOrNull(body.path("defender").path("id").asText(null)));
    }

    private static UUID uuidOrNull(String text) {
        try {
            return text == null ? null : UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** GREEN, YELLOW or RED from the reader's side of the battle; null when the report is not a battle. */
    static String result(String kind, JsonNode body) {
        boolean attacker = ATTACKER_KINDS.contains(kind);
        if (!attacker && !DEFENDER_KINDS.contains(kind)) {
            return null;
        }
        if (kind.equals("ATTACK_LOST") || kind.equals("DEFENSE_LOST") || kind.equals("VILLAGE_LOST")) {
            return "RED";
        }
        JsonNode side = body.path(attacker ? "attackerTroops" : "defenderTroops");
        long sent = 0;
        long lost = 0;
        for (var entry : side.path("units").properties()) {
            sent += entry.getValue().asLong(0);
        }
        for (var entry : side.path("lost").properties()) {
            lost += entry.getValue().asLong(0);
        }
        if (attacker && sent > 0 && lost >= sent) {
            return "RED";
        }
        return lost == 0 ? "GREEN" : "YELLOW";
    }

    @Transactional
    public ReportBulkResponse markAllReportsRead(String authorizationHeader, UUID worldId) {
        GamePlayer player = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        return new ReportBulkResponse(reportRepository.markAllRead(player.getId(), access.now()));
    }

    /** Deletes the given reports (starred ones too, since they were picked), or every read, unstarred one when ids is null. */
    @Transactional
    public ReportBulkResponse deleteReports(String authorizationHeader, UUID worldId, List<UUID> ids) {
        GamePlayer player = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        if (ids == null) {
            return new ReportBulkResponse(reportRepository.deleteRead(player.getId()));
        }
        if (ids.size() > 500) {
            throw GameException.badRequest("REPORT_TOO_MANY", "Apague no máximo 500 relatórios de uma vez.");
        }
        List<GameReport> own = reportRepository.findAllByPlayerIdAndIdIn(player.getId(), ids);
        reportRepository.deleteAll(own);
        return new ReportBulkResponse(own.size());
    }

    @Transactional
    public ReportSummary starReport(String authorizationHeader, UUID reportId, boolean starred) {
        GameReport report = ownReport(authorizationHeader, reportId);
        report.setStarred(starred);
        return summary(report);
    }

    @Transactional
    public ReportResponse report(String authorizationHeader, UUID reportId) {
        GameReport report = ownReport(authorizationHeader, reportId);
        if (report.getReadAt() == null) {
            report.setReadAt(access.now());
        }
        JsonNode body = objectMapper.readTree(report.getPayload());
        PageRequest one = PageRequest.of(0, 1);
        List<UUID> older = reportRepository.olderThan(report.getPlayerId(), report.getEventAt(), report.getId(), one);
        List<UUID> newer = reportRepository.newerThan(report.getPlayerId(), report.getEventAt(), report.getId(), one);
        return new ReportResponse(
                report.getId(),
                report.getKind(),
                report.getTitle(),
                report.getEventAt(),
                body,
                report.isStarred(),
                result(report.getKind(), body),
                older.isEmpty() ? null : older.get(0),
                newer.isEmpty() ? null : newer.get(0)
        );
    }

    @Transactional
    public void deleteReport(String authorizationHeader, UUID reportId) {
        reportRepository.delete(ownReport(authorizationHeader, reportId));
    }

    private GameReport ownReport(String authorizationHeader, UUID reportId) {
        AppUser user = access.requireUser(authorizationHeader);
        GameReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> GameException.notFound("REPORT_NOT_FOUND", "Relatório não encontrado."));
        GamePlayer player = playerRepository.findById(report.getPlayerId()).orElseThrow();
        if (!access.actsFor(user, player)) {
            throw GameException.notFound("REPORT_NOT_FOUND", "Relatório não encontrado.");
        }
        return report;
    }

    // ------------------------------------------------------------- helpers

    private static double distance(GameVillage a, GameVillage b) {
        return CombatResolver.distance(a.getX(), a.getY(), b.getX(), b.getY());
    }

    static Map<UnitType, Integer> parseUnits(Map<String, Integer> raw) {
        Map<UnitType, Integer> units = new EnumMap<>(UnitType.class);
        if (raw == null) {
            return units;
        }
        raw.forEach((name, amount) -> {
            UnitType unit;
            try {
                unit = UnitType.valueOf(name.trim().toUpperCase());
            } catch (IllegalArgumentException exception) {
                throw GameException.badRequest("UNKNOWN_UNIT", "Unidade desconhecida.");
            }
            if (amount == null || amount < 0) {
                throw GameException.badRequest("COMMAND_INVALID_AMOUNT", "Quantidade inválida.");
            }
            if (amount > 0) {
                units.merge(unit, amount, Integer::sum);
            }
        });
        return units;
    }

    private static boolean isCancellable(GameCommand command, Instant now) {
        return command.getType() != CommandType.RETURN
                && Duration.between(command.getSentAt(), now).compareTo(CANCEL_WINDOW) < 0;
    }

    private Map<UUID, GameVillage> villagesOf(List<GameCommand> commands) {
        Set<UUID> ids = new HashSet<>();
        commands.forEach(command -> {
            ids.add(command.getSourceVillageId());
            ids.add(command.getTargetVillageId());
        });
        return villageRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(GameVillage::getId, Function.identity(), (a, b) -> a, HashMap::new));
    }

    private Map<UUID, GamePlayer> players(java.util.Collection<GameVillage> villages) {
        Set<UUID> ids = villages.stream()
                .map(GameVillage::getPlayerId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        return playerRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
    }

    private static VillageRefResponse ref(GameVillage village, Map<UUID, GamePlayer> players) {
        if (village == null) {
            return null;
        }
        GamePlayer player = village.getPlayerId() == null ? null : players.get(village.getPlayerId());
        return new VillageRefResponse(village.getId(), village.getName(), village.getX(), village.getY(),
                player == null ? null : player.getName());
    }

    private CommandResponse toCommand(
            GameCommand command,
            UUID viewerVillageId,
            Map<UUID, GameVillage> villages,
            Map<UUID, GamePlayer> players,
            Instant now
    ) {
        boolean outgoing = command.getOriginVillageId().equals(viewerVillageId);
        boolean hideUnits = !outgoing && command.getType() == CommandType.ATTACK;
        Instant spottedAt = null;
        UnitType slowest = null;
        if (hideUnits) {
            GameVillage source = villages.get(command.getSourceVillageId());
            GameVillage target = villages.get(command.getTargetVillageId());
            int radius = target == null ? 0 : GameFormulas.watchtowerRadius(target.level(BuildingType.WATCHTOWER));
            if (source != null && radius > 0) {
                spottedAt = GameFormulas.spottedAt(command.getSentAt(), command.getArrivesAt(), distance(source, target), radius);
                slowest = GameFormulas.slowestUnit(command.getUnits());
            }
        }
        boolean spotted = spottedAt != null && slowest != null && !now.isBefore(spottedAt);
        ResourceAmounts loot = command.getType() == CommandType.RETURN
                ? new ResourceAmounts(command.getLootWood(), command.getLootStone(), command.getLootIron())
                : null;
        return new CommandResponse(
                command.getId(),
                command.getType().name(),
                outgoing ? "OUTGOING" : "INCOMING",
                ref(villages.get(command.getSourceVillageId()), players),
                ref(villages.get(command.getTargetVillageId()), players),
                command.getSentAt(),
                command.getArrivesAt(),
                hideUnits ? null : names(command.getUnits()),
                loot,
                outgoing && isCancellable(command, now),
                spottedAt,
                spotted ? slowest.name() : null,
                hideUnits ? command.getLabel() : null,
                hideUnits ? command.getLabelBy() : null
        );
    }

    private static SupportResponse toSupport(GameSupport support, Map<UUID, GameVillage> villages, Map<UUID, GamePlayer> players) {
        return new SupportResponse(
                support.getId(),
                ref(villages.get(support.getOriginVillageId()), players),
                ref(villages.get(support.getHostVillageId()), players),
                names(support.getUnits())
        );
    }

    private static Map<String, Integer> names(Map<UnitType, Integer> units) {
        Map<String, Integer> result = new LinkedHashMap<>();
        units.forEach((unit, amount) -> result.put(unit.name(), amount));
        return result;
    }
}
