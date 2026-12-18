package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;

public final class VacationDtos {

    private VacationDtos() {
    }

    public record VacationRequest(int days) {
    }

    /**
     * {@code status}: NONE, PENDING (booked, not started) or ACTIVE. {@code availableAt} is when a new
     * vacation can be booked, or null when it can be booked now.
     */
    public record VacationResponse(
            String status,
            Instant startsAt,
            Instant endsAt,
            Instant availableAt,
            int minDays,
            int maxDays,
            long delayMinutes,
            int cooldownDays,
            Instant serverTime
    ) {
    }
}
