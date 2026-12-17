package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.PopulationResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ProductionRates;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Every village of the player in one table. */
public final class OverviewDtos {

    private OverviewDtos() {
    }

    /** What a queue is working on: the current item, how many follow it, and when the queue empties. */
    public record QueueSummary(String label, Integer level, int items, Instant currentFinishesAt, Instant allFinishAt) {
    }

    public record OverviewVillage(
            UUID id,
            String name,
            int x,
            int y,
            int points,
            ResourceAmounts resources,
            ProductionRates production,
            long storageCapacity,
            PopulationResponse population,
            int loyalty,
            /** Units at home (hero and emissary included); missing units are zero. */
            Map<String, Integer> units,
            QueueSummary building,
            QueueSummary recruiting,
            QueueSummary research,
            int wounded,
            int incomingAttacks,
            Instant nextAttackAt,
            int incomingSupport,
            int movements
    ) {
    }

    public record OverviewResponse(
            Instant serverTime,
            List<OverviewVillage> villages,
            ResourceAmounts totalResources,
            ProductionRates totalProduction,
            Map<String, Integer> totalUnits,
            int totalIncomingAttacks
    ) {
    }
}
