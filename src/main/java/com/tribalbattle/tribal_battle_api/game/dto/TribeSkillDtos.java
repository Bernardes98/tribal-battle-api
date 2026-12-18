package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.UUID;

public final class TribeSkillDtos {

    private TribeSkillDtos() {
    }

    public record DonationRequest(
            @NotNull UUID villageId,
            @Min(0) long wood,
            @Min(0) long stone,
            @Min(0) long iron
    ) {
    }

    /** {@code nextCost} is null at the top level. Bonuses are fractions: 0.06 = +6%. */
    public record TribeSkillResponse(
            String skill,
            String label,
            String effect,
            int level,
            int maxLevel,
            double perLevel,
            double bonus,
            Long nextCost
    ) {
    }

    public record DonorResponse(UUID playerId, String name, long donated, boolean me) {
    }

    public record TribeSkillsResponse(
            UUID tribeId,
            long treasury,
            boolean canManage,
            List<TribeSkillResponse> skills,
            List<DonorResponse> donors
    ) {
    }
}
