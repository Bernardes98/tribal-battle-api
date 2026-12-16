package com.tribalbattle.tribal_battle_api.game.dto;

import java.util.Map;
import java.util.UUID;

/**
 * JSON bodies stored in reports. Unit maps are keyed by unit type name.
 */
public final class ReportPayloads {

    private ReportPayloads() {
    }

    public record VillageRef(UUID id, String name, int x, int y, UUID playerId, String playerName) {
    }

    public record TroopLine(Map<String, Integer> units, Map<String, Integer> lost) {
    }

    public record Loot(long wood, long stone, long iron, long capacity) {
    }

    public record ScoutInfo(
            GameDtos.ResourceAmounts resources,
            Map<String, Integer> buildings
    ) {
    }

    public record BattleReport(
            VillageRef attacker,
            VillageRef defender,
            boolean attackerWon,
            double luck,
            TroopLine attackerTroops,
            /** Null when the attacker learned nothing about the defenders. */
            TroopLine defenderTroops,
            int wallBefore,
            int wallAfter,
            String damagedBuilding,
            int damagedFrom,
            int damagedTo,
            Loot loot,
            ScoutInfo scouted,
            /** Null when no emissary reached the village. */
            Integer loyaltyBefore,
            Integer loyaltyAfter,
            boolean conquered
    ) {
    }

    public record SupportReport(
            VillageRef origin,
            VillageRef host,
            Map<String, Integer> units
    ) {
    }

    public record TransportReport(
            VillageRef origin,
            VillageRef target,
            long wood,
            long stone,
            long iron,
            boolean trade
    ) {
    }
}
