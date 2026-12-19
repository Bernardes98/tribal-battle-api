package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.PoliticalDtos.PoliticalResponse;
import com.tribalbattle.tribal_battle_api.game.dto.PoliticalDtos.PoliticalVillage;
import com.tribalbattle.tribal_battle_api.game.dto.PoliticalDtos.TribeArea;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeRelation;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRelationRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository.VillagePoints;
import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Who holds which part of the map, for the political map. */
@Service
@RequiredArgsConstructor
public class PoliticalService {

    private final GameAccess access;
    private final GameVillageRepository villageRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeRelationRepository relationRepository;

    @Transactional(readOnly = true)
    public PoliticalResponse political(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        GameWorld world = access.requireWorld(worldId);
        GamePlayer me = access.requirePlayer(user, worldId);
        List<VillagePoints> villages = villageRepository.villagePoints(worldId).stream()
                .filter(v -> v.getPlayerId() != null).toList();
        Map<UUID, UUID> tribeOf = memberRepository.findAllByPlayerIdIn(villages.stream()
                        .map(VillagePoints::getPlayerId).distinct().toList())
                .stream().collect(Collectors.toMap(GameTribeMember::getPlayerId, GameTribeMember::getTribeId));
        Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));

        Map<UUID, long[]> totals = new HashMap<>();
        for (VillagePoints v : villages) {
            UUID tribeId = tribeOf.get(v.getPlayerId());
            if (tribeId != null) {
                long[] t = totals.computeIfAbsent(tribeId, id -> new long[2]);
                t[0]++;
                t[1] += v.getPoints();
            }
        }
        UUID myTribe = memberRepository.findById(me.getId()).map(GameTribeMember::getTribeId).orElse(null);
        Map<UUID, GameTribeRelation.Type> relations = myTribe == null ? Map.of()
                : relationRepository.findAllByTribeId(myTribe).stream()
                        .collect(Collectors.toMap(GameTribeRelation::getOtherTribeId, GameTribeRelation::getType));

        List<UUID> order = totals.entrySet().stream()
                .sorted((a, b) -> Long.compare(b.getValue()[1], a.getValue()[1]))
                .map(Map.Entry::getKey)
                .filter(id -> tribes.containsKey(id))
                .toList();
        Map<UUID, Integer> index = new HashMap<>();
        List<TribeArea> areas = new ArrayList<>();
        for (UUID id : order) {
            GameTribe tribe = tribes.get(id);
            long[] t = totals.get(id);
            String relation = id.equals(myTribe) ? "MINE"
                    : relations.containsKey(id) ? relations.get(id).name() : null;
            index.put(id, areas.size());
            areas.add(new TribeArea(id, tribe.getTag(), tribe.getName(), t[0], t[1], relation,
                    com.tribalbattle.tribal_battle_api.game.service.TribeService.tribeCrest(tribe)));
        }
        List<PoliticalVillage> points = villages.stream()
                .map(v -> {
                    UUID tribeId = tribeOf.get(v.getPlayerId());
                    Integer i = tribeId == null ? null : index.get(tribeId);
                    return new PoliticalVillage(v.getX(), v.getY(), Objects.requireNonNullElse(i, -1));
                })
                .toList();
        return new PoliticalResponse(world.getSize(), areas, points);
    }
}
