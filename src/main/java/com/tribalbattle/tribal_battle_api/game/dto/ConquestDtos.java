package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ConquestDtos {

    private ConquestDtos() {
    }

    /** One side of a conquest; playerId is null for a barbarian village. */
    public record Side(UUID playerId, String playerName, UUID tribeId, String tribeTag) {
    }

    public record ConquestResponse(
            UUID id,
            UUID villageId,
            String villageName,
            int x,
            int y,
            int points,
            Side winner,
            Side loser,
            Instant conqueredAt
    ) {
    }

    public record WorldSummary(long players, long tribes, long villages, long barbarianVillages, long conquestsToday) {
    }

    public record ConquestFeedResponse(
            /** ALL, TRIBE (won by my tribe) or AGAINST (lost by my tribe). */
            String filter,
            /** Whether the viewer has a tribe, so the tribe filters make sense. */
            boolean hasTribe,
            WorldSummary summary,
            List<ConquestResponse> conquests
    ) {
    }
}
