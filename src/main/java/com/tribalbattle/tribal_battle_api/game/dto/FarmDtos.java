package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Farm assistant: two saved troop groups and the barbarian villages around. */
public final class FarmDtos {

    private FarmDtos() {
    }

    /** A saved group (slot A or B) with how much it carries. */
    public record FarmTemplateResponse(String slot, Map<String, Integer> units, long carry) {
    }

    /**
     * A barbarian village near the selected village.
     * {@code outcome} is CLEAN, LOSSES or DEFEAT for the player's last attack there, or null.
     */
    public record FarmTargetResponse(
            UUID villageId,
            String name,
            int x,
            int y,
            int points,
            double distance,
            Instant lastAttackAt,
            String outcome,
            Long loot,
            Long capacity,
            int attacksOnTheWay,
            Long travelMillisA,
            Long travelMillisB
    ) {
    }

    public record FarmResponse(
            List<FarmTemplateResponse> templates,
            Map<String, Integer> unitsHome,
            List<FarmTargetResponse> targets
    ) {
    }

    public record FarmSendRequest(@NotNull UUID targetVillageId, @NotBlank String slot) {
    }
}
