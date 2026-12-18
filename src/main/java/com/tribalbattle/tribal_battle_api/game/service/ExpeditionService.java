package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.ExpeditionDtos.ExpeditionActiveResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ExpeditionDtos.ExpeditionOfferResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ExpeditionDtos.ExpeditionsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Expedition;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Expeditions: send villagers gathering, one at a time, and collect what they bring back. */
@Service
@RequiredArgsConstructor
public class ExpeditionService {

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GameWorldRepository worldRepository;

    @Transactional(readOnly = true)
    public ExpeditionsResponse state(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        return response(access.requirePlayer(user, worldId), access.now());
    }

    @Transactional
    public ExpeditionsResponse start(String authorizationHeader, UUID worldId, int slot) {
        AppUser user = access.requireUser(authorizationHeader);
        GamePlayer player = access.requirePlayer(user, worldId);
        GameWorld world = worldRepository.findById(worldId).orElseThrow();
        GameAccess.requireOpen(world);
        if (player.getExpeditionSlot() != null) {
            throw GameException.conflict("EXPEDITION_BUSY", "Já há uma expedição fora. Colete o que ela trouxer antes de mandar outra.");
        }
        if (slot < 0 || slot >= Expedition.LENGTHS.size()) {
            throw GameException.badRequest("EXPEDITION_BAD_SLOT", "Escolha uma das três expedições.");
        }
        Expedition.Offer offer = offers(player).get(slot);
        Instant now = access.now();
        player.setExpeditionSlot(slot);
        player.setExpeditionStartedAt(now);
        player.setExpeditionEndsAt(now.plus(offer.length().duration()));
        player.setExpeditionWood(offer.reward().wood());
        player.setExpeditionStone(offer.reward().stone());
        player.setExpeditionIron(offer.reward().iron());
        playerRepository.save(player);
        return response(player, now);
    }

    /** Brings the haul into this village, up to the warehouse limit, and shows three new offers. */
    @Transactional
    public ExpeditionsResponse collect(String authorizationHeader, UUID villageId) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(context.world());
        GamePlayer player = context.player();
        if (player.getExpeditionSlot() == null) {
            throw GameException.conflict("EXPEDITION_NONE", "Nenhuma expedição fora agora.");
        }
        if (player.getExpeditionEndsAt().isAfter(context.now())) {
            throw GameException.conflict("EXPEDITION_NOT_READY", "A expedição ainda não voltou.");
        }
        GameVillage village = context.village();
        long cap = VillageEngine.storageCapacity(village);
        village.setWood(Math.max(village.getWood(), Math.min(cap, village.getWood() + player.getExpeditionWood())));
        village.setStone(Math.max(village.getStone(), Math.min(cap, village.getStone() + player.getExpeditionStone())));
        village.setIron(Math.max(village.getIron(), Math.min(cap, village.getIron() + player.getExpeditionIron())));
        villageRepository.save(village);

        player.setExpeditionRound(player.getExpeditionRound() + 1);
        player.setExpeditionSlot(null);
        player.setExpeditionStartedAt(null);
        player.setExpeditionEndsAt(null);
        player.setExpeditionWood(null);
        player.setExpeditionStone(null);
        player.setExpeditionIron(null);
        playerRepository.save(player);
        return response(player, context.now());
    }

    private List<Expedition.Offer> offers(GamePlayer player) {
        long points = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId()).stream()
                .mapToLong(GameVillage::getPoints).sum();
        return Expedition.offers(player.getId(), player.getExpeditionRound(), points);
    }

    private ExpeditionsResponse response(GamePlayer player, Instant now) {
        List<Expedition.Offer> offers = offers(player);
        List<ExpeditionOfferResponse> list = offers.stream()
                .map(o -> new ExpeditionOfferResponse(o.slot(), o.site().name(), o.site().label(), o.length().label(),
                        o.length().duration().toSeconds(),
                        new ResourceAmounts(o.reward().wood(), o.reward().stone(), o.reward().iron())))
                .toList();
        ExpeditionActiveResponse active = null;
        if (player.getExpeditionSlot() != null) {
            Expedition.Offer offer = offers.get(player.getExpeditionSlot());
            active = new ExpeditionActiveResponse(player.getExpeditionSlot(), offer.site().label(), offer.length().label(),
                    player.getExpeditionStartedAt(), player.getExpeditionEndsAt(),
                    !player.getExpeditionEndsAt().isAfter(now),
                    new ResourceAmounts(player.getExpeditionWood(), player.getExpeditionStone(), player.getExpeditionIron()));
        }
        return new ExpeditionsResponse(list, active);
    }
}
