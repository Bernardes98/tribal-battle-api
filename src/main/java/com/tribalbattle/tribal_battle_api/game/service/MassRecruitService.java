package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.MassRecruitDtos.MassRecruitLine;
import com.tribalbattle.tribal_battle_api.game.dto.MassRecruitDtos.MassRecruitOrder;
import com.tribalbattle.tribal_battle_api.game.dto.MassRecruitDtos.MassRecruitRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MassRecruitDtos.MassRecruitResult;
import com.tribalbattle.tribal_battle_api.game.dto.MassRecruitDtos.MassRecruitState;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Recruiting in many villages at once. Each order goes through the normal recruitment of its
 * village, in its own transaction, so one order that cannot be paid does not stop the others.
 */
@Service
@RequiredArgsConstructor
public class MassRecruitService {

    private final GameAccess access;
    private final GameService gameService;
    private final GameVillageRepository villageRepository;

    public MassRecruitState state(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        GamePlayer player = access.requirePlayer(user, worldId);
        return new MassRecruitState(villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId()).stream()
                .map(village -> gameService.village(authorizationHeader, village.getId()))
                .toList());
    }

    public MassRecruitResult recruit(String authorizationHeader, UUID worldId, MassRecruitRequest request) {
        AppUser user = access.requireUser(authorizationHeader);
        GamePlayer player = access.requirePlayer(user, worldId);
        Map<UUID, GameVillage> mine = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId()).stream()
                .collect(Collectors.toMap(GameVillage::getId, Function.identity()));

        List<MassRecruitLine> lines = new ArrayList<>();
        int queued = 0;
        for (MassRecruitOrder order : request.orders()) {
            GameVillage village = mine.get(order.villageId());
            if (village == null) {
                lines.add(new MassRecruitLine(order.villageId(), null, order.unit(), order.amount(), false,
                        "VILLAGE_NOT_FOUND", "Aldeia não encontrada."));
                continue;
            }
            try {
                gameService.recruit(authorizationHeader, village.getId(), order.unit(), order.amount());
                lines.add(new MassRecruitLine(village.getId(), village.getName(), order.unit(), order.amount(), true, null, null));
                queued++;
            } catch (GameException e) {
                lines.add(new MassRecruitLine(village.getId(), village.getName(), order.unit(), order.amount(), false,
                        e.getCode(), e.getMessage()));
            }
        }
        return new MassRecruitResult(queued, lines.size() - queued, lines, state(authorizationHeader, worldId));
    }
}
