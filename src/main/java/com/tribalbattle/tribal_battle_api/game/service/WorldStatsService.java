package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.WorldStatsDtos.BiggestVillage;
import com.tribalbattle.tribal_battle_api.game.dto.WorldStatsDtos.Conqueror;
import com.tribalbattle.tribal_battle_api.game.dto.WorldStatsDtos.ContinentShare;
import com.tribalbattle.tribal_battle_api.game.dto.WorldStatsDtos.Day;
import com.tribalbattle.tribal_battle_api.game.dto.WorldStatsDtos.Overview;
import com.tribalbattle.tribal_battle_api.game.dto.WorldStatsDtos.TribeConqueror;
import com.tribalbattle.tribal_battle_api.game.dto.WorldStatsDtos.WorldStatsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameConquest;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameConquestRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerPointsDayRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerPointsDayRepository.WorldDay;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository.VillagePoints;
import com.tribalbattle.tribal_battle_api.game.rules.Continent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Numbers about the whole world: size, growth, who conquers the most and where people live. */
@Service
@RequiredArgsConstructor
public class WorldStatsService {

    public static final int WINDOW_DAYS = 14;
    private static final int TOP = 5;

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameConquestRepository conquestRepository;
    private final GamePlayerPointsDayRepository pointsDayRepository;

    @Transactional(readOnly = true)
    public WorldStatsResponse stats(String authorizationHeader, UUID worldId) {
        access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        GameWorld world = access.requireWorld(worldId);
        Instant now = access.now();

        List<VillagePoints> all = villageRepository.villagePoints(worldId);
        List<VillagePoints> owned = all.stream().filter(v -> v.getPlayerId() != null).toList();
        Set<UUID> owners = owned.stream().map(VillagePoints::getPlayerId).collect(Collectors.toSet());
        long players = playerRepository.countByWorldId(worldId);
        List<GameTribeMember> members = memberRepository.findAllByPlayerIdIn(
                playerRepository.findAllByWorldId(worldId).stream().map(GamePlayer::getId).toList());
        Map<UUID, UUID> tribeOf = members.stream()
                .collect(Collectors.toMap(GameTribeMember::getPlayerId, GameTribeMember::getTribeId));
        Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        long totalPoints = owned.stream().mapToLong(VillagePoints::getPoints).sum();
        List<GameConquest> week = conquestRepository.findAllByWorldIdAndConqueredAtGreaterThanEqual(worldId,
                now.minus(Duration.ofDays(7)));
        long day1 = week.stream().filter(c -> !c.getConqueredAt().isBefore(now.minus(Duration.ofDays(1)))).count();

        Overview overview = new Overview(world.getName(), world.getCreatedAt(),
                Math.max(0, Duration.between(world.getCreatedAt(), now).toDays()),
                players,
                tribeOf.values().stream().distinct().filter(tribes::containsKey).count(),
                tribeOf.size(),
                owned.size(),
                all.size() - owned.size(),
                totalPoints,
                owners.isEmpty() ? 0 : totalPoints / owners.size(),
                day1,
                week.size());

        return new WorldStatsResponse(overview, days(worldId, now), conquerors(week, tribeOf, tribes),
                tribeConquerors(week), biggest(worldId), continents(owned), WINDOW_DAYS);
    }

    private List<Day> days(UUID worldId, Instant now) {
        LocalDate today = PointsHistoryService.dayOf(now);
        LocalDate from = today.minusDays(WINDOW_DAYS - 1);
        Map<LocalDate, WorldDay> snapshots = pointsDayRepository.worldDays(worldId, from).stream()
                .collect(Collectors.toMap(WorldDay::getDay, Function.identity()));
        Map<LocalDate, Long> conquests = conquestRepository.findAllByWorldIdAndConqueredAtGreaterThanEqual(worldId,
                        from.atStartOfDay(java.time.ZoneOffset.UTC).toInstant()).stream()
                .collect(Collectors.groupingBy(c -> PointsHistoryService.dayOf(c.getConqueredAt()), Collectors.counting()));
        List<Day> days = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(today); d = d.plusDays(1)) {
            WorldDay s = snapshots.get(d);
            long c = conquests.getOrDefault(d, 0L);
            // Days before the first snapshot are left out, so the chart starts when the history does.
            if (s == null && days.isEmpty() && c == 0) {
                continue;
            }
            days.add(new Day(d, s == null ? 0 : s.getPoints(), s == null ? 0 : s.getVillages(),
                    s == null ? 0 : s.getPlayers(), c));
        }
        return days;
    }

    private List<Conqueror> conquerors(List<GameConquest> week, Map<UUID, UUID> tribeOf, Map<UUID, GameTribe> tribes) {
        Map<UUID, List<GameConquest>> byPlayer = week.stream().collect(Collectors.groupingBy(GameConquest::getNewOwnerId));
        return byPlayer.entrySet().stream()
                .map(e -> {
                    List<GameConquest> list = e.getValue();
                    GameConquest last = list.stream().max(Comparator.comparing(GameConquest::getConqueredAt)).orElseThrow();
                    GameTribe tribe = tribes.get(tribeOf.get(e.getKey()));
                    return new Conqueror(e.getKey(), last.getNewOwnerName(), tribe == null ? null : tribe.getTag(),
                            list.size(), list.stream().mapToLong(GameConquest::getPoints).sum());
                })
                .sorted(Comparator.comparingLong(Conqueror::conquests).reversed()
                        .thenComparing(Comparator.comparingLong(Conqueror::pointsTaken).reversed())
                        .thenComparing(Conqueror::name))
                .limit(TOP)
                .toList();
    }

    private List<TribeConqueror> tribeConquerors(List<GameConquest> week) {
        Map<UUID, String> tags = new HashMap<>();
        Map<UUID, long[]> counts = new LinkedHashMap<>();
        for (GameConquest c : week) {
            boolean internal = c.getNewTribeId() != null && c.getNewTribeId().equals(c.getOldTribeId());
            if (internal) {
                continue;
            }
            if (c.getNewTribeId() != null) {
                tags.put(c.getNewTribeId(), c.getNewTribeTag());
                counts.computeIfAbsent(c.getNewTribeId(), id -> new long[2])[0]++;
            }
            if (c.getOldTribeId() != null) {
                tags.putIfAbsent(c.getOldTribeId(), c.getOldTribeTag());
                counts.computeIfAbsent(c.getOldTribeId(), id -> new long[2])[1]++;
            }
        }
        return counts.entrySet().stream()
                .map(e -> new TribeConqueror(e.getKey(), tags.get(e.getKey()), e.getValue()[0] + e.getValue()[1],
                        e.getValue()[0], e.getValue()[1]))
                .filter(t -> t.gained() > 0)
                .sorted(Comparator.comparingLong(TribeConqueror::gained).reversed()
                        .thenComparingLong(TribeConqueror::lost)
                        .thenComparing(t -> t.tag() == null ? "" : t.tag()))
                .limit(TOP)
                .toList();
    }

    private BiggestVillage biggest(UUID worldId) {
        return villageRepository.findFirstByWorldIdAndPlayerIdIsNotNullOrderByPointsDescCreatedAtAsc(worldId)
                .map(v -> new BiggestVillage(v.getId(), v.getName(), v.getX(), v.getY(), v.getPoints(), v.getPlayerId(),
                        playerRepository.findById(v.getPlayerId()).map(GamePlayer::getName).orElse("?")))
                .orElse(null);
    }

    private List<ContinentShare> continents(List<VillagePoints> owned) {
        Map<Integer, long[]> totals = new HashMap<>();
        Map<Integer, Set<UUID>> people = new HashMap<>();
        for (VillagePoints v : owned) {
            int k = Continent.of(v.getX(), v.getY());
            long[] t = totals.computeIfAbsent(k, key -> new long[2]);
            t[0]++;
            t[1] += v.getPoints();
            people.computeIfAbsent(k, key -> new HashSet<>()).add(v.getPlayerId());
        }
        return totals.entrySet().stream()
                .map(e -> new ContinentShare(Continent.label(e.getKey()), e.getValue()[0], people.get(e.getKey()).size(),
                        e.getValue()[1]))
                .sorted(Comparator.comparingLong(ContinentShare::villages).reversed()
                        .thenComparing(Comparator.comparingLong(ContinentShare::points).reversed()))
                .limit(6)
                .toList();
    }
}
