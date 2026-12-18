package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.ConquestDtos.ConquestFeedResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ConquestDtos.ConquestResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ConquestDtos.Side;
import com.tribalbattle.tribal_battle_api.game.dto.ConquestDtos.WorldSummary;
import com.tribalbattle.tribal_battle_api.game.entity.GameConquest;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameConquestRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.DailyReward;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The world's latest conquests and a short summary of the world. */
@Service
@RequiredArgsConstructor
public class ConquestService {

    public static final int FEED_SIZE = 50;
    public static final int HISTORY_SIZE = 10;

    private final GameAccess access;
    private final GameConquestRepository conquestRepository;
    private final GamePlayerRepository playerRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRepository tribeRepository;
    private final GameVillageRepository villageRepository;

    @Transactional
    public ConquestFeedResponse feed(String authorizationHeader, UUID worldId, String filter) {
        GamePlayer me = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        access.catchUp();
        GameWorld world = access.requireWorld(worldId);
        String mode = filter == null || filter.isBlank() ? "ALL" : filter.trim().toUpperCase(Locale.ROOT);
        if (!List.of("ALL", "TRIBE", "AGAINST").contains(mode)) {
            throw GameException.badRequest("CONQUEST_FILTER", "Filtro inválido.");
        }
        UUID tribeId = memberRepository.findById(me.getId()).map(GameTribeMember::getTribeId).orElse(null);
        PageRequest page = PageRequest.of(0, FEED_SIZE);
        List<GameConquest> rows;
        if (mode.equals("ALL")) {
            rows = conquestRepository.findAllByWorldIdOrderByConqueredAtDescIdDesc(world.getId(), page);
        } else if (tribeId == null) {
            rows = List.of();
        } else if (mode.equals("TRIBE")) {
            rows = conquestRepository.findAllByWorldIdAndNewTribeIdOrderByConqueredAtDescIdDesc(world.getId(), tribeId, page);
        } else {
            rows = conquestRepository.findAllByWorldIdAndOldTribeIdOrderByConqueredAtDescIdDesc(world.getId(), tribeId, page);
        }
        return new ConquestFeedResponse(mode, tribeId != null, summary(world.getId(), access.now()),
                rows.stream().map(ConquestService::toResponse).toList());
    }

    /** Conquests a player made or suffered, newest first, for their profile. */
    public List<ConquestResponse> history(UUID playerId) {
        return conquestRepository.involving(playerId, PageRequest.of(0, HISTORY_SIZE)).stream()
                .map(ConquestService::toResponse)
                .toList();
    }

    private WorldSummary summary(UUID worldId, Instant now) {
        long villages = villageRepository.countByWorldId(worldId);
        long owned = villageRepository.countByWorldIdAndPlayerIdIsNotNull(worldId);
        Instant dayStart = DailyReward.today(now).atStartOfDay(NightAndMorale.ZONE).toInstant();
        return new WorldSummary(
                playerRepository.countByWorldId(worldId),
                tribeRepository.countByWorldId(worldId),
                villages,
                villages - owned,
                conquestRepository.countByWorldIdAndConqueredAtGreaterThanEqual(worldId, dayStart));
    }

    static ConquestResponse toResponse(GameConquest c) {
        return new ConquestResponse(
                c.getId(),
                c.getVillageId(),
                c.getVillageName(),
                c.getX(),
                c.getY(),
                c.getPoints(),
                new Side(c.getNewOwnerId(), c.getNewOwnerName(), c.getNewTribeId(), c.getNewTribeTag()),
                new Side(c.getOldOwnerId(), c.getOldOwnerName(), c.getOldTribeId(), c.getOldTribeTag()),
                c.getConqueredAt());
    }
}
