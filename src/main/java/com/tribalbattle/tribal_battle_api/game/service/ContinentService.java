package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.ContinentDtos.ContinentResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ContinentDtos.ContinentsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ContinentDtos.PlayerShare;
import com.tribalbattle.tribal_battle_api.game.dto.ContinentDtos.TribeShare;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository.VillagePoints;
import com.tribalbattle.tribal_battle_api.game.rules.Continent;
import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Who holds each continent of the map. */
@Service
@RequiredArgsConstructor
public class ContinentService {

    private final GameAccess access;
    private final GameVillageRepository villageRepository;
    private final GamePlayerRepository playerRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRepository tribeRepository;

    @Transactional(readOnly = true)
    public ContinentsResponse continents(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.requireWorld(worldId);
        GamePlayer me = access.requirePlayer(user, worldId);
        List<VillagePoints> villages = villageRepository.villagePoints(worldId);
        Map<UUID, UUID> tribeOfPlayer = memberRepository.findAllByPlayerIdIn(villages.stream()
                        .map(VillagePoints::getPlayerId).filter(java.util.Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(GameTribeMember::getPlayerId, GameTribeMember::getTribeId));
        Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        UUID myTribe = tribeOfPlayer.get(me.getId());

        Map<Integer, List<VillagePoints>> byContinent = new TreeMap<>();
        for (VillagePoints v : villages) {
            byContinent.computeIfAbsent(Continent.of(v.getX(), v.getY()), k -> new ArrayList<>()).add(v);
        }
        Map<UUID, String> names = new HashMap<>();
        List<ContinentResponse> result = new ArrayList<>();
        // Your continent is the one of your first village.
        Integer myContinent = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(me.getId()).stream().findFirst()
                .map(v -> Continent.of(v.getX(), v.getY())).orElse(null);
        for (var entry : byContinent.entrySet()) {
            int number = entry.getKey();
            long barbarians = 0;
            long points = 0;
            Map<UUID, long[]> perPlayer = new HashMap<>();
            Map<UUID, long[]> perTribe = new HashMap<>();
            for (VillagePoints v : entry.getValue()) {
                if (v.getPlayerId() == null) {
                    barbarians++;
                    continue;
                }
                points += v.getPoints();
                long[] p = perPlayer.computeIfAbsent(v.getPlayerId(), id -> new long[2]);
                p[0] += v.getPoints();
                p[1]++;
                UUID tribeId = tribeOfPlayer.get(v.getPlayerId());
                if (tribeId != null) {
                    long[] t = perTribe.computeIfAbsent(tribeId, id -> new long[2]);
                    t[0] += v.getPoints();
                    t[1]++;
                }
            }
            long total = points;
            List<TribeShare> top = perTribe.entrySet().stream()
                    .sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0]))
                    .limit(3)
                    .map(e -> {
                        GameTribe t = tribes.get(e.getKey());
                        return new TribeShare(t.getId(), t.getTag(), t.getName(), e.getValue()[0], e.getValue()[1],
                                percent(e.getValue()[0], total));
                    })
                    .toList();
            PlayerShare topPlayer = perPlayer.entrySet().stream()
                    .max(Comparator.comparingLong(e -> e.getValue()[0]))
                    .map(e -> new PlayerShare(e.getKey(), names.computeIfAbsent(e.getKey(),
                            id -> playerRepository.findById(id).map(GamePlayer::getName).orElse("?")),
                            e.getValue()[0], e.getValue()[1]))
                    .orElse(null);
            boolean mine = perPlayer.containsKey(me.getId());
            String myShare = myTribe == null || !perTribe.containsKey(myTribe) ? null
                    : percent(perTribe.get(myTribe)[0], total) + "%";
            result.add(new ContinentResponse(Continent.label(number), number, Continent.minX(number), Continent.minY(number),
                    entry.getValue().size(), barbarians, perPlayer.size(), points, top, topPlayer, mine, myShare));
        }
        return new ContinentsResponse(Continent.SIZE, myContinent == null ? null : Continent.label(myContinent), result);
    }

    private static int percent(long part, long total) {
        return total == 0 ? 0 : (int) (part * 100 / total);
    }
}
