package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.SearchDtos.PlayerHit;
import com.tribalbattle.tribal_battle_api.game.dto.SearchDtos.SearchResponse;
import com.tribalbattle.tribal_battle_api.game.dto.SearchDtos.TribeHit;
import com.tribalbattle.tribal_battle_api.game.dto.SearchDtos.VillageHit;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds players, tribes and villages of a world by name, and villages by coordinates
 * ("500|500", "500 500", "500,500"). Exact matches come first, then names that start with the
 * query, then the rest.
 */
@Service
@RequiredArgsConstructor
public class SearchService {

    public static final int PER_GROUP = 8;
    /** Villages shown around searched coordinates, nearest first. */
    static final int AROUND = 3;
    private static final Pattern COORDS = Pattern.compile("^\\(?\\s*(\\d{1,4})\\s*[|,;/\\s]\\s*(\\d{1,4})\\s*\\)?(?:\\s*k\\d{1,3})?$");

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameVillageRepository villageRepository;

    @Transactional(readOnly = true)
    public SearchResponse search(String authorizationHeader, UUID worldId, String rawQuery) {
        access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        String query = rawQuery == null ? "" : rawQuery.strip().replaceAll("\\s+", " ");
        if (query.length() > 60) {
            query = query.substring(0, 60);
        }
        Matcher coords = COORDS.matcher(query.toLowerCase(Locale.ROOT));
        if (coords.matches()) {
            int x = Integer.parseInt(coords.group(1));
            int y = Integer.parseInt(coords.group(2));
            List<GameVillage> around = villageRepository.findAllByWorldIdAndXBetweenAndYBetween(worldId, x - AROUND, x + AROUND, y - AROUND, y + AROUND)
                    .stream()
                    .sorted(Comparator.comparingDouble((GameVillage v) -> Math.hypot(v.getX() - x, v.getY() - y)).thenComparing(GameVillage::getName))
                    .limit(PER_GROUP)
                    .toList();
            return new SearchResponse(query, x, y, List.of(), List.of(), villageHits(around));
        }
        if (query.length() < 2) {
            return new SearchResponse(query, null, null, List.of(), List.of(), List.of());
        }
        String needle = query.toLowerCase(Locale.ROOT);

        List<GamePlayer> players = best(merge(playerRepository.findTop20ByWorldIdAndNameStartingWithIgnoreCase(worldId, query), playerRepository.findTop20ByWorldIdAndNameContainingIgnoreCase(worldId, query), GamePlayer::getId), GamePlayer::getName, needle);
        String pattern = "%" + needle.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        List<GameTribe> tribes = tribeRepository.search(worldId, pattern, PageRequest.of(0, 20)).stream()
                .sorted(Comparator.comparingInt((GameTribe t) -> Math.min(rank(t.getTag(), needle), rank(t.getName(), needle)))
                        .thenComparing(GameTribe::getName, String.CASE_INSENSITIVE_ORDER))
                .limit(PER_GROUP)
                .toList();
        List<GameVillage> villages = best(merge(villageRepository.findTop20ByWorldIdAndNameStartingWithIgnoreCaseOrderByPointsDesc(worldId, query), villageRepository.findTop20ByWorldIdAndNameContainingIgnoreCaseOrderByPointsDesc(worldId, query), GameVillage::getId), GameVillage::getName, needle);

        return new SearchResponse(query, null, null, playerHits(players), tribeHits(tribes), villageHits(villages));
    }

    /** Names that start with the query first, so they are not crowded out by ones that only contain it. */
    private static <T> List<T> merge(List<T> starting, List<T> containing, Function<T, UUID> id) {
        Map<UUID, T> all = new java.util.LinkedHashMap<>();
        starting.forEach(t -> all.put(id.apply(t), t));
        containing.forEach(t -> all.putIfAbsent(id.apply(t), t));
        return new ArrayList<>(all.values());
    }

    private static <T> List<T> best(List<T> found, Function<T, String> name, String needle) {
        return found.stream()
                .sorted(Comparator.comparingInt((T t) -> rank(name.apply(t), needle)))
                .limit(PER_GROUP)
                .toList();
    }

    /** 0 = same text, 1 = starts with the query, 2 = contains it. */
    static int rank(String text, String needle) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        if (t.equals(needle)) {
            return 0;
        }
        return t.startsWith(needle) ? 1 : 2;
    }

    private List<PlayerHit> playerHits(List<GamePlayer> players) {
        if (players.isEmpty()) {
            return List.of();
        }
        List<UUID> ids = players.stream().map(GamePlayer::getId).toList();
        Map<UUID, GameTribe> tribeOf = tribesOf(ids);
        Map<UUID, long[]> score = new HashMap<>();
        for (GameVillage v : villageRepository.findAllByPlayerIdIn(ids)) {
            long[] s = score.computeIfAbsent(v.getPlayerId(), k -> new long[2]);
            s[0] += v.getPoints() == null ? 0 : v.getPoints();
            s[1]++;
        }
        List<PlayerHit> hits = new ArrayList<>();
        for (GamePlayer p : players) {
            GameTribe t = tribeOf.get(p.getId());
            long[] s = score.getOrDefault(p.getId(), new long[2]);
            hits.add(new PlayerHit(p.getId(), p.getName(), t == null ? null : t.getTag(), t == null ? null : t.getId(), s[0], (int) s[1]));
        }
        return hits;
    }

    private List<TribeHit> tribeHits(List<GameTribe> tribes) {
        return tribes.stream()
                .map(t -> new TribeHit(t.getId(), t.getName(), t.getTag(), TribeService.tribeCrest(t), (int) memberRepository.countByTribeId(t.getId())))
                .toList();
    }

    private List<VillageHit> villageHits(List<GameVillage> villages) {
        if (villages.isEmpty()) {
            return List.of();
        }
        Set<UUID> owners = new HashSet<>();
        villages.forEach(v -> {
            if (v.getPlayerId() != null) {
                owners.add(v.getPlayerId());
            }
        });
        Map<UUID, String> names = new HashMap<>();
        playerRepository.findAllById(owners).forEach(p -> names.put(p.getId(), p.getName()));
        Map<UUID, GameTribe> tribeOf = tribesOf(owners);
        return villages.stream().map(v -> {
            GameTribe t = v.getPlayerId() == null ? null : tribeOf.get(v.getPlayerId());
            return new VillageHit(v.getId(), v.getName(), v.getX(), v.getY(), v.getPoints() == null ? 0 : v.getPoints(),
                    v.getPlayerId(), v.getPlayerId() == null ? null : names.get(v.getPlayerId()), t == null ? null : t.getTag());
        }).toList();
    }

    private Map<UUID, GameTribe> tribesOf(Collection<UUID> playerIds) {
        if (playerIds.isEmpty()) {
            return Map.of();
        }
        List<GameTribeMember> members = memberRepository.findAllByPlayerIdIn(playerIds);
        Map<UUID, GameTribe> tribes = new HashMap<>();
        tribeRepository.findAllById(members.stream().map(GameTribeMember::getTribeId).distinct().toList()).forEach(t -> tribes.put(t.getId(), t));
        Map<UUID, GameTribe> byPlayer = new HashMap<>();
        members.forEach(m -> {
            GameTribe t = tribes.get(m.getTribeId());
            if (t != null) {
                byPlayer.put(m.getPlayerId(), t);
            }
        });
        return byPlayer;
    }
}
