package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ScheduledCommandDtos {

    private ScheduledCommandDtos() {
    }

    /** Give either {@code sendAt} (when the troops leave) or {@code arriveAt} (when they should land). */
    public record ScheduleCommandRequest(
            UUID targetVillageId,
            String type,
            Map<String, Integer> units,
            String trebuchetTarget,
            Instant sendAt,
            Instant arriveAt
    ) {
    }

    public record ScheduledCommandResponse(
            UUID id,
            String type,
            VillageRefResponse origin,
            VillageRefResponse target,
            Map<String, Integer> units,
            Instant sendAt,
            /** The landing time asked for, or the expected one when planned by departure. */
            Instant arriveAt,
            /** PENDING, SENT or FAILED. */
            String status,
            String error,
            Instant createdAt
    ) {
    }

    /** {@code pending}: soonest first; {@code recent}: the last sent or failed ones. */
    public record ScheduledCommandsResponse(
            List<ScheduledCommandResponse> pending,
            List<ScheduledCommandResponse> recent,
            int maxPending,
            long minLeadSeconds,
            long maxAheadHours
    ) {
    }
}
