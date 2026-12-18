package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/**
 * Copies the tribe skill levels onto each village of a player, so production and combat read them
 * from the village. Called whenever membership or skill levels change, and when a village changes owner.
 */
@Component
@RequiredArgsConstructor
public class TribeBonusSync {

    private final GameTribeMemberRepository memberRepository;
    private final GameTribeRepository tribeRepository;
    private final GameVillageRepository villageRepository;

    public record Levels(int harvest, int defense, int attack) {
        public static final Levels NONE = new Levels(0, 0, 0);

        public static Levels of(GameTribe tribe) {
            return new Levels(tribe.getSkillHarvest(), tribe.getSkillDefense(), tribe.getSkillAttack());
        }
    }

    public Levels levels(UUID playerId) {
        if (playerId == null) {
            return Levels.NONE;
        }
        return memberRepository.findById(playerId)
                .flatMap(member -> tribeRepository.findById(member.getTribeId()))
                .map(Levels::of)
                .orElse(Levels.NONE);
    }

    public static void apply(GameVillage village, Levels levels) {
        village.setTribeHarvest(levels.harvest());
        village.setTribeDefense(levels.defense());
        village.setTribeAttack(levels.attack());
    }

    /** Production up to {@code now} keeps the old rate; the new levels count from then on. */
    public void refresh(GameWorld world, Collection<UUID> playerIds, Instant now) {
        if (playerIds.isEmpty()) {
            return;
        }
        for (GameVillage village : villageRepository.findAllByPlayerIdIn(playerIds)) {
            Levels levels = levels(village.getPlayerId());
            if (village.getTribeHarvest() == levels.harvest()
                    && village.getTribeDefense() == levels.defense()
                    && village.getTribeAttack() == levels.attack()) {
                continue;
            }
            VillageEngine.synchronize(village, world.getSpeed(), now);
            apply(village, levels);
        }
    }
}
