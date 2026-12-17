package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ResearchDtos {

    private ResearchDtos() {
    }

    public record StartResearchRequest(@NotBlank String technology) {
    }

    public record MintRequest(@Min(1) @Max(100) int amount) {
    }

    public record NextResearchLevel(
            int level,
            ResourceAmounts cost,
            long seconds,
            /** Forge or Hall level needed. */
            int buildingLevel
    ) {
    }

    public record TechnologyResponse(
            String code,
            String label,
            String description,
            /** FORGE or VILLAGE. */
            String category,
            /** Unit unlocked, or null for upgrades. */
            String unit,
            String building,
            String prerequisite,
            int level,
            int queuedLevel,
            int maxLevel,
            NextResearchLevel next,
            /** Why the next level cannot start now, or null. */
            String blocker
    ) {
    }

    public record ResearchOrderResponse(
            UUID id,
            String technology,
            String label,
            String category,
            int targetLevel,
            Instant startedAt,
            Instant finishesAt
    ) {
    }

    public record ResearchBonuses(
            double attack,
            double defense,
            double production,
            double storage,
            double travel,
            double construction
    ) {
    }

    public record ResearchResponse(
            UUID villageId,
            int forgeLevel,
            int hallLevel,
            Instant serverTime,
            ResearchBonuses bonuses,
            List<TechnologyResponse> technologies,
            List<ResearchOrderResponse> queue
    ) {
    }

    public record CourtResponse(
            UUID villageId,
            int courtLevel,
            int coins,
            ResourceAmounts coinCost,
            /** Coins the village can mint with what is in the warehouse. */
            int maxMintable,
            int emissariesOwned,
            int villagesOwned,
            /** Coins asked for the next emissary. */
            int nextEmissaryCoins,
            ResourceAmounts emissaryCost
    ) {
    }
}
