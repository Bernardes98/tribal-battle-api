package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class SimulatorDtos {

    private SimulatorDtos() {
    }

    public record SimulateRequest(
            @NotNull Map<String, Integer> attackers,
            @NotNull Map<String, Integer> defenders,
            @Min(0) @Max(20) int wall,
            @Min(0) @Max(5) int attackResearch,
            @Min(0) @Max(5) int defenseResearch,
            /** Morale in percent, 30 to 100. */
            @Min(30) @Max(100) int morale,
            boolean night,
            String attackerItem,
            String defenderItem,
            /** Tribe skill levels (Fúria da tribo / Escudos unidos); null counts as 0. */
            @Min(0) @Max(5) Integer attackTribe,
            @Min(0) @Max(5) Integer defenseTribe
    ) {
    }

    public record SimulationResult(
            String label,
            double luck,
            boolean battle,
            boolean attackerWon,
            long attackPower,
            long defensePower,
            Map<String, Integer> attackerLost,
            Map<String, Integer> defenderLost,
            Map<String, Integer> attackerSurvivors,
            Map<String, Integer> defenderSurvivors,
            int wallDuring,
            int wallAfter,
            long carry,
            int scoutsLost,
            /** Population of the troops each side lost. */
            int attackerLostPopulation,
            int defenderLostPopulation
    ) {
    }

    public record SimulationResponse(List<SimulationResult> results) {
    }

    /** A starting point for the simulator: your troops at home, what you know about the target. */
    public record SimulationPrefill(
            Map<String, Integer> attackers,
            int attackResearch,
            /** Fúria da tribo level of your tribe. */
            int attackTribe,
            String attackerItem,
            int morale,
            boolean night,
            String targetName,
            int targetX,
            int targetY,
            boolean barbarian,
            /** From your latest report on this village, or empty. */
            Map<String, Integer> defenders,
            Integer wall,
            /** Escudos unidos level of the target's tribe (0 for barbarians). */
            int defenseTribe,
            /** When that report happened, or null when you know nothing. */
            Instant intelAt
    ) {
    }
}
