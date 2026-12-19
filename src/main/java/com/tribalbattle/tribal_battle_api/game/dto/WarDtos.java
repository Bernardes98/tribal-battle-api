package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.ProfileDtos.CrestDto;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class WarDtos {

    private WarDtos() {
    }

    public record WarPlayer(UUID playerId, String name, long kills, long loot, int conquests) {
    }

    /** One side of a war. {@code exists} is false once the tribe dissolved. */
    public record WarSide(UUID tribeId, String tag, String name, CrestDto crest, boolean exists,
                          int attacks, long kills, long loot, int conquests, List<WarPlayer> top) {
    }

    /**
     * A war and its score. {@code mySide} is "A", "B" or null; {@code canAct} when the viewer can offer or
     * accept peace for their side; {@code peaceOfferedBy} is the side waiting for an answer.
     */
    public record WarResponse(
            UUID id,
            WarSide a,
            WarSide b,
            String declaredBy,
            String reason,
            Instant startedAt,
            Instant endedAt,
            String endReason,
            boolean active,
            String peaceOfferedBy,
            String mySide,
            boolean canAct
    ) {
    }

    public record WarsResponse(List<WarResponse> wars) {
    }

    public record DeclareWarRequest(@NotNull UUID otherTribeId, @Size(max = 200) String reason) {
    }
}
