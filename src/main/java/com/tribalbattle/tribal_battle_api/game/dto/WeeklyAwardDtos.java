package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class WeeklyAwardDtos {

    private WeeklyAwardDtos() {
    }

    public record AwardResponse(
            UUID id,
            LocalDate weekStart,
            String category,
            int place,
            long score,
            GameDtos.ResourceAmounts prize,
            /** Null while the prize waits to be claimed. */
            Instant claimedAt
    ) {
    }

    public record WinnerResponse(String category, int place, UUID playerId, String playerName, long score, boolean me) {
    }

    /**
     * pending: your prizes waiting to be claimed. lastWeek / winners: the podium of the last week
     * handed out (null and empty before the first). nextAwardAt: when this week's podium is decided.
     * prizes: resources of each kind for 1st, 2nd and 3rd.
     */
    public record WeeklyAwardsResponse(
            List<AwardResponse> pending,
            LocalDate lastWeek,
            List<WinnerResponse> winners,
            Instant nextAwardAt,
            List<Long> prizes
    ) {
    }

    public record ClaimAwardRequest(UUID villageId) {
    }

    /** A podium place shown on the player's profile. */
    public record TrophyResponse(LocalDate weekStart, String category, int place) {
    }
}
