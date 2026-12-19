package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeWar;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeWarPlayer;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeWarPlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeWarRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Adds each battle between two tribes at war to the war's score. Runs inside the command
 * processor's serialized transaction, like {@link FeatRecorder}.
 */
@Component
@RequiredArgsConstructor
public class WarScore {

    private final GameTribeMemberRepository memberRepository;
    private final GameTribeWarRepository warRepository;
    private final GameTribeWarPlayerRepository warPlayerRepository;
    private final GamePlayerRepository playerRepository;

    /**
     * @param defeated     population of defender troops the attack defeated
     * @param defended     population of attacker troops the defence defeated
     */
    public void attack(UUID attackerId, UUID defenderId, long defeated, long defended, long loot, boolean conquered) {
        if (attackerId == null || defenderId == null || attackerId.equals(defenderId)) {
            return;
        }
        UUID attackerTribe = memberRepository.findById(attackerId).map(GameTribeMember::getTribeId).orElse(null);
        UUID defenderTribe = memberRepository.findById(defenderId).map(GameTribeMember::getTribeId).orElse(null);
        if (attackerTribe == null || defenderTribe == null || attackerTribe.equals(defenderTribe)) {
            return;
        }
        List<GameTribeWar> wars = warRepository.findActiveBetween(attackerTribe, defenderTribe);
        for (GameTribeWar war : wars) {
            boolean attackerIsA = war.getTribeA().equals(attackerTribe);
            if (attackerIsA) {
                war.setAttacksA(war.getAttacksA() + 1);
                war.setKillsA(war.getKillsA() + defeated);
                war.setKillsB(war.getKillsB() + defended);
                war.setLootA(war.getLootA() + loot);
                war.setConquestsA(war.getConquestsA() + (conquered ? 1 : 0));
            } else {
                war.setAttacksB(war.getAttacksB() + 1);
                war.setKillsB(war.getKillsB() + defeated);
                war.setKillsA(war.getKillsA() + defended);
                war.setLootB(war.getLootB() + loot);
                war.setConquestsB(war.getConquestsB() + (conquered ? 1 : 0));
            }
            warRepository.save(war);
            add(war.getId(), attackerId, attackerIsA ? "A" : "B", defeated, loot, conquered ? 1 : 0);
            add(war.getId(), defenderId, attackerIsA ? "B" : "A", defended, 0, 0);
        }
    }

    private void add(UUID warId, UUID playerId, String side, long kills, long loot, int conquests) {
        if (kills <= 0 && loot <= 0 && conquests <= 0) {
            return;
        }
        GameTribeWarPlayer row = warPlayerRepository.findById(new GameTribeWarPlayer.Key(warId, playerId))
                .orElseGet(() -> GameTribeWarPlayer.builder()
                        .warId(warId)
                        .playerId(playerId)
                        .side(side)
                        .playerName(playerRepository.findById(playerId).map(p -> p.getName()).orElse("?"))
                        .build());
        row.setKills(row.getKills() + kills);
        row.setLoot(row.getLoot() + loot);
        row.setConquests(row.getConquests() + conquests);
        warPlayerRepository.save(row);
    }
}
