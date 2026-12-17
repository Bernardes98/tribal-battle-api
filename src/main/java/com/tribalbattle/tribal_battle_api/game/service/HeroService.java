package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.HeroDtos.HeroItemResponse;
import com.tribalbattle.tribal_battle_api.game.dto.HeroDtos.HeroPlace;
import com.tribalbattle.tribal_battle_api.game.dto.HeroDtos.HeroResponse;
import com.tribalbattle.tribal_battle_api.game.dto.HeroDtos.HeroStats;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerItem;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerItemRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.HeroItem;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The player's single hero and the items it found.
 */
@Service
@RequiredArgsConstructor
public class HeroService {

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GamePlayerItemRepository itemRepository;

    @Transactional(readOnly = true)
    public HeroResponse hero(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GameWorld world = access.requireWorld(worldId);
        return toHero(world, access.requirePlayer(user, worldId));
    }

    @Transactional
    public HeroResponse equip(String authorizationHeader, UUID worldId, String code) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GameWorld world = access.requireWorld(worldId);
        GamePlayer player = access.requirePlayer(user, worldId);
        HeroItem item = parse(code);
        if (item != null && itemRepository.findAllByPlayerIdOrderByFoundAtAsc(player.getId()).stream()
                .noneMatch(owned -> owned.getItem() == item)) {
            throw GameException.conflict("ITEM_NOT_FOUND_YET", "Seu Herói ainda não encontrou este item.");
        }
        if (away(player.getId())) {
            throw GameException.conflict("HERO_AWAY", "Troque o item quando o Herói estiver em uma aldeia.");
        }
        player.setHeroItem(item);
        playerRepository.saveAndFlush(player);
        return toHero(world, player);
    }

    private boolean away(UUID playerId) {
        return villageRepository.unitsMarching(playerId, UnitType.HERO.name())
                + villageRepository.unitsSupporting(playerId, UnitType.HERO.name()) > 0;
    }

    private HeroResponse toHero(GameWorld world, GamePlayer player) {
        Instant now = access.now();
        List<GameVillage> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
        villages.forEach(village -> VillageEngine.synchronize(village, world.getSpeed(), now));

        String status = "NONE";
        HeroPlace place = null;
        Instant readyAt = null;
        boolean away = away(player.getId());
        for (GameVillage village : villages) {
            if (village.unitCount(UnitType.HERO) > 0) {
                status = "HOME";
                place = place(village);
                break;
            }
            for (RecruitOrder order : village.getRecruitOrders()) {
                if (order.getUnit() == UnitType.HERO && order.remaining() > 0) {
                    status = "TRAINING";
                    place = place(village);
                    readyAt = order.getFinishesAt();
                }
            }
        }
        if (status.equals("NONE") && away) {
            status = "AWAY";
        }
        HeroPlace shrine = villages.stream()
                .filter(village -> village.level(BuildingType.SHRINE) > 0)
                .findFirst()
                .map(HeroService::place)
                .orElse(null);

        Map<HeroItem, GamePlayerItem> found = itemRepository.findAllByPlayerIdOrderByFoundAtAsc(player.getId()).stream()
                .collect(Collectors.toMap(GamePlayerItem::getItem, Function.identity()));
        List<HeroItemResponse> items = Arrays.stream(HeroItem.values())
                .map(item -> new HeroItemResponse(
                        item.name(),
                        item.label(),
                        item.unit().name(),
                        item.description(),
                        item.attack(),
                        item.defense(),
                        item.siege(),
                        found.containsKey(item),
                        found.containsKey(item) ? found.get(item).getFoundAt() : null
                ))
                .toList();
        UnitType hero = UnitType.HERO;
        return new HeroResponse(
                status,
                place,
                readyAt,
                player.getHeroItem() == null ? null : player.getHeroItem().name(),
                !away,
                new HeroStats(hero.attack(), hero.defense(), hero.defenseCavalry(), hero.carry(), hero.minutesPerField()),
                shrine,
                found.size(),
                items
        );
    }

    private static HeroPlace place(GameVillage village) {
        return new HeroPlace(village.getId(), village.getName(), village.getX(), village.getY());
    }

    private static HeroItem parse(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return HeroItem.valueOf(code.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("UNKNOWN_ITEM", "Item desconhecido.");
        }
    }
}
