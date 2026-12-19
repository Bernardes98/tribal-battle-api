package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.AchievementResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.AchievementsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.EventsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.FeatRankResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.FeatRankingResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.MedalResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.ProgressSummaryResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.QuestResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.QuestsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.TribeFeatRankResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ProgressDtos.WorldEventResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeRef;
import com.tribalbattle.tribal_battle_api.game.entity.BuildOrder;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerAchievement;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerQuest;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerAchievementRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository.FeatTotals;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerQuestRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Achievement;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.ProgressMetric;
import com.tribalbattle.tribal_battle_api.game.rules.Quest;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.rules.WorldEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

/**
 * Starter quests, medals, world events and the weekly feat rankings.
 *
 * <p>Medals are checked whenever the player looks at their progress; checking is serialized
 * so two polls never unlock the same medal twice.</p>
 */
@Slf4j
@Service
public class ProgressService {

    private static final int RANK_SIZE = 20;
    private static final LocalDate BEGINNING = LocalDate.of(2000, 1, 1);
    private static final List<String> CATEGORIES = List.of("ATTACK", "DEFENSE", "LOOT", "CONQUESTS");

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRepository tribeRepository;
    private final GamePlayerFeatRepository featRepository;
    private final GamePlayerAchievementRepository achievementRepository;
    private final GamePlayerQuestRepository questRepository;
    private final TransactionTemplate transaction;
    private final TransactionTemplate readOnly;
    private final TransactionTemplate newTransaction;
    private final Object unlockLock = new Object();

    public ProgressService(
            GameAccess access,
            GamePlayerRepository playerRepository,
            GameVillageRepository villageRepository,
            GameTribeMemberRepository memberRepository,
            GameTribeRepository tribeRepository,
            GamePlayerFeatRepository featRepository,
            GamePlayerAchievementRepository achievementRepository,
            GamePlayerQuestRepository questRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.access = access;
        this.playerRepository = playerRepository;
        this.villageRepository = villageRepository;
        this.memberRepository = memberRepository;
        this.tribeRepository = tribeRepository;
        this.featRepository = featRepository;
        this.achievementRepository = achievementRepository;
        this.questRepository = questRepository;
        this.transaction = new TransactionTemplate(transactionManager);
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // -------------------------------------------------------------- events

    public EventsResponse events(String authorizationHeader, UUID worldId) {
        access.requireUser(authorizationHeader);
        return events(access.requireWorld(worldId), access.now());
    }

    static EventsResponse events(GameWorld world, Instant now) {
        if (!world.eventsOn()) {
            return new EventsResponse(null, null, now);
        }
        WorldEvent.Occurrence active = WorldEvent.activeAt(world.getCreatedAt(), now);
        WorldEvent.Occurrence next = WorldEvent.nextAfter(world.getCreatedAt(), now);
        return new EventsResponse(event(active), event(next), now);
    }

    private static WorldEventResponse event(WorldEvent.Occurrence occurrence) {
        if (occurrence == null) {
            return null;
        }
        return new WorldEventResponse(occurrence.kind().name(), occurrence.kind().label(), occurrence.kind().description(),
                occurrence.startsAt(), occurrence.endsAt());
    }

    // ------------------------------------------------------------ progress

    public ProgressSummaryResponse summary(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        Instant now = access.now();
        return transaction.execute(status -> {
            GameWorld world = access.requireWorld(worldId);
            GamePlayer player = access.requirePlayer(user, worldId);
            Snapshot snapshot = snapshot(player, now);
            List<GamePlayerAchievement> unlocked = unlock(player, snapshot, now);
            int fresh = (int) unlocked.stream().filter(a -> !a.getSeen()).count();
            int ready = (int) Arrays.stream(Quest.values()).filter(q -> questStatus(q, snapshot).equals("READY")).count();
            return new ProgressSummaryResponse(ready, fresh, events(world, now));
        });
    }

    public AchievementsResponse achievements(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        Instant now = access.now();
        return transaction.execute(status -> {
            GamePlayer player = access.requirePlayer(user, worldId);
            Snapshot snapshot = snapshot(player, now);
            Map<String, GamePlayerAchievement> unlocked = unlock(player, snapshot, now).stream()
                    .collect(Collectors.toMap(GamePlayerAchievement::getCode, Function.identity()));
            List<AchievementResponse> list = Arrays.stream(Achievement.values())
                    .map(achievement -> {
                        GamePlayerAchievement row = unlocked.get(achievement.name());
                        long progress = Math.min(achievement.target(),
                                snapshot.value(achievement.metric(), achievement.building(), null));
                        return new AchievementResponse(achievement.name(), achievement.label(), achievement.description(),
                                row == null ? progress : achievement.target(), achievement.target(),
                                row == null ? null : row.getUnlockedAt(), row == null || row.getSeen(),
                                achievement.tier().name(), achievement.title());
                    })
                    .toList();
            long known = unlocked.keySet().stream().filter(code -> Achievement.find(code) != null).count();
            String active = unlocked.containsKey(player.getTitle()) && Achievement.find(player.getTitle()) != null ? player.getTitle() : null;
            return new AchievementsResponse(list, (int) known, Achievement.values().length, active);
        });
    }

    /** Shows the title of one of the player's medals after their name, or takes it off. */
    public AchievementsResponse chooseTitle(String authorizationHeader, UUID worldId, String code) {
        AppUser user = access.requireUser(authorizationHeader);
        transaction.executeWithoutResult(status -> {
            GamePlayer player = access.requirePlayer(user, worldId);
            if (code == null || code.isBlank()) {
                player.setTitle(null);
                return;
            }
            Achievement achievement = Achievement.find(code.trim().toUpperCase(java.util.Locale.ROOT));
            if (achievement == null) {
                throw GameException.notFound("TITLE_NOT_FOUND", "Título não encontrado.");
            }
            boolean earned = achievementRepository.findAllByPlayerId(player.getId()).stream()
                    .anyMatch(row -> row.getCode().equals(achievement.name()));
            if (!earned) {
                throw GameException.conflict("TITLE_LOCKED", "Conquiste a medalha \u201c" + achievement.label() + "\u201d para usar este título.");
            }
            player.setTitle(achievement.name());
        });
        return achievements(authorizationHeader, worldId);
    }

    public void markAchievementsSeen(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        transaction.executeWithoutResult(status -> {
            GamePlayer player = access.requirePlayer(user, worldId);
            achievementRepository.findAllByPlayerId(player.getId()).forEach(row -> row.setSeen(true));
        });
    }

    public List<MedalResponse> medals(String authorizationHeader, UUID playerId) {
        access.requireUser(authorizationHeader);
        return readOnly.execute(status -> {
            playerRepository.findById(playerId)
                    .orElseThrow(() -> GameException.notFound("PLAYER_NOT_FOUND", "Jogador não encontrado."));
            return achievementRepository.findAllByPlayerId(playerId).stream()
                    .map(row -> {
                        Achievement achievement = parseAchievement(row.getCode());
                        return achievement == null ? null : new MedalResponse(row.getCode(), achievement.label(),
                                achievement.description(), row.getUnlockedAt(), achievement.tier().name(), achievement.title());
                    })
                    .filter(java.util.Objects::nonNull)
                    .sorted(Comparator.comparing(MedalResponse::unlockedAt))
                    .toList();
        });
    }

    public QuestsResponse quests(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        Instant now = access.now();
        return readOnly.execute(status -> quests(snapshot(access.requirePlayer(user, worldId), now)));
    }

    public QuestsResponse claim(String authorizationHeader, UUID villageId, String code) {
        Quest quest = parseQuest(code);
        return transaction.execute(status -> {
            GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
            Snapshot snapshot = snapshot(context.player(), context.now());
            String questStatus = questStatus(quest, snapshot);
            if (questStatus.equals("CLAIMED")) {
                throw GameException.conflict("QUEST_ALREADY_CLAIMED", "Esta recompensa já foi resgatada.");
            }
            if (!questStatus.equals("READY")) {
                throw GameException.conflict("QUEST_NOT_DONE", "Conclua a missão antes de resgatar a recompensa.");
            }
            GameVillage village = context.village();
            long cap = VillageEngine.storageCapacity(village);
            Resources reward = quest.reward();
            village.setWood(Math.max(village.getWood(), Math.min(cap, village.getWood() + reward.wood())));
            village.setStone(Math.max(village.getStone(), Math.min(cap, village.getStone() + reward.stone())));
            village.setIron(Math.max(village.getIron(), Math.min(cap, village.getIron() + reward.iron())));
            villageRepository.save(village);
            questRepository.save(GamePlayerQuest.builder()
                    .playerId(context.player().getId())
                    .code(quest.name())
                    .claimedAt(context.now())
                    .build());
            snapshot.claimed().add(quest.name());
            return quests(snapshot);
        });
    }

    private QuestsResponse quests(Snapshot snapshot) {
        List<QuestResponse> list = Arrays.stream(Quest.values())
                .map(quest -> new QuestResponse(
                        quest.name(),
                        quest.label(),
                        quest.description(),
                        Math.min(quest.target(), snapshot.value(quest.metric(), quest.building(), quest.unit())),
                        quest.target(),
                        new ResourceAmounts(quest.reward().wood(), quest.reward().stone(), quest.reward().iron()),
                        questStatus(quest, snapshot)))
                .toList();
        int ready = (int) list.stream().filter(q -> q.status().equals("READY")).count();
        int claimed = (int) list.stream().filter(q -> q.status().equals("CLAIMED")).count();
        return new QuestsResponse(list, ready, claimed);
    }

    private static String questStatus(Quest quest, Snapshot snapshot) {
        if (snapshot.claimed().contains(quest.name())) {
            return "CLAIMED";
        }
        return snapshot.value(quest.metric(), quest.building(), quest.unit()) >= quest.target() ? "READY" : "OPEN";
    }

    /** Unlocks every medal the player now qualifies for and returns all of the player's medals. */
    private List<GamePlayerAchievement> unlock(GamePlayer player, Snapshot snapshot, Instant now) {
        synchronized (unlockLock) {
            List<GamePlayerAchievement> rows = achievementRepository.findAllByPlayerId(player.getId());
            Set<String> have = rows.stream().map(GamePlayerAchievement::getCode).collect(Collectors.toSet());
            boolean changed = false;
            for (Achievement achievement : Achievement.values()) {
                if (have.contains(achievement.name())
                        || snapshot.value(achievement.metric(), achievement.building(), null) < achievement.target()) {
                    continue;
                }
                // Committed on its own, so a request that waits for the lock sees it, and a request in
                // another instance that won the race only costs us a skipped insert.
                try {
                    newTransaction.executeWithoutResult(status -> achievementRepository.saveAndFlush(GamePlayerAchievement.builder()
                            .playerId(player.getId())
                            .code(achievement.name())
                            .unlockedAt(now)
                            .seen(false)
                            .build()));
                } catch (DataIntegrityViolationException exception) {
                    log.debug("Medal {} already unlocked by another request", achievement, exception);
                }
                changed = true;
            }
            return changed ? achievementRepository.findAllByPlayerId(player.getId()) : rows;
        }
    }

    // ------------------------------------------------------------ snapshot

    /** What quests and medals measure, read without writing the villages back. */
    private record Snapshot(
            long loot,
            long attack,
            long defense,
            long conquests,
            List<GameVillage> villages,
            boolean inTribe,
            Set<String> claimed,
            Instant now
    ) {
        long value(ProgressMetric metric, BuildingType building, UnitType unit) {
            return switch (metric) {
                case LOOT -> loot;
                case ATTACK -> attack;
                case DEFENSE -> defense;
                case CONQUESTS -> conquests;
                case VILLAGES -> villages.size();
                case TRIBE -> inTribe ? 1 : 0;
                case QUESTS -> claimed.size();
                case POINTS -> villages.stream().mapToLong(v -> v.getPoints() == null ? 0 : v.getPoints()).sum();
                case BUILDING -> villages.stream().mapToLong(v -> builtLevel(v, building, now)).max().orElse(0);
                case UNITS -> villages.stream().mapToLong(v -> unitsHome(v, unit, now)).sum();
            };
        }
    }

    private Snapshot snapshot(GamePlayer player, Instant now) {
        FeatTotals totals = featRepository.totalsOf(player.getId()).orElse(null);
        List<GameVillage> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
        boolean inTribe = memberRepository.findById(player.getId()).isPresent();
        Set<String> claimed = questRepository.findAllByPlayerId(player.getId()).stream()
                .map(GamePlayerQuest::getCode)
                .collect(Collectors.toCollection(java.util.HashSet::new));
        return new Snapshot(
                totals == null ? 0 : nz(totals.getLoot()),
                totals == null ? 0 : nz(totals.getAttack()),
                totals == null ? 0 : nz(totals.getDefense()),
                totals == null ? 0 : nz(totals.getConquests()),
                villages,
                inTribe,
                claimed,
                now
        );
    }

    /** Level counting constructions that have finished but were not applied yet. */
    static int builtLevel(GameVillage village, BuildingType building, Instant now) {
        int level = village.level(building);
        for (BuildOrder order : village.getBuildOrders()) {
            if (order.getBuilding() == building && !order.getFinishesAt().isAfter(now)) {
                level = Math.max(level, order.getTargetLevel());
            }
        }
        return level;
    }

    /** Units at home counting recruits that finished but were not applied yet. */
    static long unitsHome(GameVillage village, UnitType unit, Instant now) {
        long count = village.unitCount(unit);
        for (RecruitOrder order : village.getRecruitOrders()) {
            if (order.getUnit() != unit || order.getStartedAt().isAfter(now)) {
                continue;
            }
            long elapsed = java.time.Duration.between(order.getStartedAt(), now).toMillis();
            long done = Math.min(order.getAmount(), elapsed / Math.max(1, order.getUnitMillis()));
            count += Math.max(0, done - order.getCompleted());
        }
        return count;
    }

    private static long nz(Long value) {
        return value == null ? 0 : value;
    }

    // ------------------------------------------------------------ rankings

    public FeatRankingResponse featRanking(String authorizationHeader, UUID worldId, String period) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        Instant now = access.now();
        boolean weekly = !"ALL".equalsIgnoreCase(period);
        LocalDate week = FeatRecorder.weekOf(now);
        return readOnly.execute(status -> {
            GamePlayer me = access.requirePlayer(user, worldId);
            List<FeatTotals> totals = featRepository.totalsSince(worldId, weekly ? week : BEGINNING);
            Map<UUID, GamePlayer> players = playerRepository.findAllById(totals.stream().map(FeatTotals::getPlayerId).toList())
                    .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
            Map<UUID, GameTribeMember> members = memberRepository.findAllByPlayerIdIn(players.keySet()).stream()
                    .collect(Collectors.toMap(GameTribeMember::getPlayerId, Function.identity()));
            Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(worldId).stream()
                    .collect(Collectors.toMap(GameTribe::getId, Function.identity()));
            UUID myTribe = memberRepository.findById(me.getId()).map(GameTribeMember::getTribeId).orElse(null);

            Map<String, List<FeatRankResponse>> playerLists = new LinkedHashMap<>();
            Map<String, FeatRankResponse> mine = new LinkedHashMap<>();
            Map<String, List<TribeFeatRankResponse>> tribeLists = new LinkedHashMap<>();
            for (String category : CATEGORIES) {
                ToLongFunction<FeatTotals> value = metric(category);
                List<FeatTotals> ordered = totals.stream()
                        .filter(row -> value.applyAsLong(row) > 0 && players.containsKey(row.getPlayerId()))
                        .sorted(Comparator.comparingLong(value).reversed())
                        .toList();
                List<FeatRankResponse> rows = new ArrayList<>();
                for (int i = 0; i < ordered.size(); i++) {
                    FeatTotals row = ordered.get(i);
                    GamePlayer player = players.get(row.getPlayerId());
                    GameTribeMember member = members.get(row.getPlayerId());
                    GameTribe tribe = member == null ? null : tribes.get(member.getTribeId());
                    FeatRankResponse rank = new FeatRankResponse(i + 1, player.getId(), player.getName(),
                            tribe == null ? null : new TribeRef(tribe.getId(), tribe.getName(), tribe.getTag()),
                            value.applyAsLong(row), player.getId().equals(me.getId()));
                    if (rank.me()) {
                        mine.put(category, rank);
                    }
                    if (i < RANK_SIZE) {
                        rows.add(rank);
                    }
                }
                playerLists.put(category, rows);

                Map<UUID, Long> byTribe = new HashMap<>();
                for (FeatTotals row : ordered) {
                    GameTribeMember member = members.get(row.getPlayerId());
                    if (member != null && tribes.containsKey(member.getTribeId())) {
                        byTribe.merge(member.getTribeId(), value.applyAsLong(row), Long::sum);
                    }
                }
                List<Map.Entry<UUID, Long>> tribeOrder = byTribe.entrySet().stream()
                        .sorted(Map.Entry.<UUID, Long>comparingByValue().reversed())
                        .limit(RANK_SIZE)
                        .toList();
                List<TribeFeatRankResponse> tribeRows = new ArrayList<>();
                for (int i = 0; i < tribeOrder.size(); i++) {
                    GameTribe tribe = tribes.get(tribeOrder.get(i).getKey());
                    tribeRows.add(new TribeFeatRankResponse(i + 1, tribe.getId(), tribe.getName(), tribe.getTag(),
                            tribeOrder.get(i).getValue(), tribe.getId().equals(myTribe)));
                }
                tribeLists.put(category, tribeRows);
            }
            return new FeatRankingResponse(weekly ? "WEEK" : "ALL", weekly ? week : null, playerLists, mine, tribeLists);
        });
    }

    private static ToLongFunction<FeatTotals> metric(String category) {
        return switch (category) {
            case "ATTACK" -> row -> nz(row.getAttack());
            case "DEFENSE" -> row -> nz(row.getDefense());
            case "LOOT" -> row -> nz(row.getLoot());
            default -> row -> nz(row.getConquests());
        };
    }

    // ------------------------------------------------------------- parsing

    private static Quest parseQuest(String code) {
        try {
            return Quest.valueOf(code.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw GameException.notFound("QUEST_NOT_FOUND", "Missão não encontrada.");
        }
    }

    private static Achievement parseAchievement(String code) {
        try {
            return Achievement.valueOf(code);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }
}
