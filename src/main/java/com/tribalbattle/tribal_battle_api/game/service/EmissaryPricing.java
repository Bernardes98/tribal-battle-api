package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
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
        List<GameVillage> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(playerId);
        long emissaries = villageRepository.emissariesMarching(playerId)
                + villageRepository.emissariesSupporting(playerId);
        for (GameVillage village : villages) {
            emissaries += village.unitCount(UnitType.EMISSARY);
            for (RecruitOrder order : village.getRecruitOrders()) {
                if (order.getUnit() == UnitType.EMISSARY) {
                    emissaries += order.remaining();
                }
            }
        }
        return new Standing((int) emissaries, villages.size());
    }
}
