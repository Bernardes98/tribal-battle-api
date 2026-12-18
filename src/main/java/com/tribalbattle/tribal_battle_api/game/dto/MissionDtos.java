package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class MissionDtos {

    private MissionDtos() {
    }

    public record ClaimMissionRequest(String period, String metric, UUID villageId) {
    }

    public record MissionResponse(
            String period,
            String metric,
            String title,
            long target,
            long progress,
            boolean completed,
            boolean claimed,
            ResourceAmounts reward
    ) {
    }

    public record MissionPeriodResponse(String period, LocalDate start, Instant endsAt, List<MissionResponse> missions) {
    }

    /** {@code claimable}: missions done but not yet claimed, for a badge. */
    public record MissionsResponse(MissionPeriodResponse day, MissionPeriodResponse week, int claimable) {
    }
}
