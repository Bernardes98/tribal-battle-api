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
            boolean conquered,
            /** Item carried by the attacking hero, or null. */
            String attackerItem,
            /** Items carried by heroes among the defenders. */
            java.util.List<String> defenderItems,
            /** Item the attacking hero found in this battle, or null. */
            String itemFound,
            /** Multiplier on the attack, 1 when the defender is not much smaller. */
            double morale,
            /** The attack arrived at night and the defense was doubled. */
            boolean night,
            /** Fallen attackers taken in by the attacker's Healing House. */
            java.util.Map<String, Integer> attackerWounded,
            /** Fallen home defenders taken in by the defender's Healing House. */
            java.util.Map<String, Integer> defenderWounded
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
