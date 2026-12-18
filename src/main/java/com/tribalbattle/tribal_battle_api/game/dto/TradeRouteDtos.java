package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TradeRouteDtos {

    private TradeRouteDtos() {
    }

    /** {@code send}: per run; {@code keep}: what the origin never goes below. {@code active} defaults to true. */
    public record TradeRouteRequest(
            UUID originVillageId,
            UUID targetVillageId,
            ResourceAmounts send,
            ResourceAmounts keep,
            Integer intervalMinutes,
            Boolean active
    ) {
    }

    public record TradeRouteResponse(
            UUID id,
            VillageRefResponse origin,
            VillageRefResponse target,
            ResourceAmounts send,
            ResourceAmounts keep,
            int intervalMinutes,
            boolean active,
            Instant nextRunAt,
            Instant lastRunAt,
            /** SENT, NO_MARKET, NO_MERCHANTS, NO_RESOURCES or null before the first run. */
            String lastStatus,
            long lastSent
    ) {
    }

    public record TradeRoutesResponse(
            List<TradeRouteResponse> routes,
            int maxRoutes,
            int minIntervalMinutes,
            int maxIntervalMinutes
    ) {
    }
}
