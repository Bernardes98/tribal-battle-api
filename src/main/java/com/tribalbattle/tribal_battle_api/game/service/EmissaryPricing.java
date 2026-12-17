package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Gold coins asked for each new emissary. The price climbs with every emissary the
 * player owns and every village already conquered.
 */
@Component
@RequiredArgsConstructor
public class EmissaryPricing {

    private final GameVillageRepository villageRepository;

    public record Standing(int emissaries, int villages) {

        /** Coins for the next {@code amount} emissaries recruited one after another. */
        public int coinsFor(int amount) {
            int total = 0;
            for (int i = 0; i < amount; i++) {
                total += GameFormulas.emissaryCoins(emissaries + i, villages);
            }
            return total;
        }
    }

    public Standing standing(UUID playerId) {
        return new Standing(owned(playerId, UnitType.EMISSARY),
                villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(playerId).size());
    }

    /** Units of a type the player owns: at home, in training, marching or supporting. */
    public int owned(UUID playerId, UnitType unit) {
        long total = villageRepository.unitsMarching(playerId, unit.name())
                + villageRepository.unitsSupporting(playerId, unit.name());
        for (GameVillage village : villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(playerId)) {
            total += village.unitCount(unit);
            for (RecruitOrder order : village.getRecruitOrders()) {
                if (order.getUnit() == unit) {
                    total += order.remaining();
                }
            }
        }
        return (int) total;
    }
}
