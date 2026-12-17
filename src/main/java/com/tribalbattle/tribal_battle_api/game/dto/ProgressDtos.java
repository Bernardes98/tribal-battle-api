package com.tribalbattle.tribal_battle_api.game.dto;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeRef;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ProgressDtos {

    private ProgressDtos() {
    }

    public record WorldEventResponse(String kind, String label, String description, Instant startsAt, Instant endsAt) {
    }

    public record EventsResponse(WorldEventResponse active, WorldEventResponse next, Instant serverTime) {
    }

    public record AchievementResponse(
            String code,
            String label,
            String description,
            long progress,
            long target,
            Instant unlockedAt,
            boolean seen
    ) {
    }

    public record AchievementsResponse(List<AchievementResponse> achievements, int unlocked, int total) {
    }

    public record MedalResponse(String code, String label, String description, Instant unlockedAt) {
    }

    /** status: OPEN (in progress), READY (reward waiting) or CLAIMED. */
    public record QuestResponse(
            String code,
            String label,
            String description,
            long progress,
            long target,
            ResourceAmounts reward,
            String status
    ) {
    }

    public record QuestsResponse(List<QuestResponse> quests, int ready, int claimed) {
    }

    public record ProgressSummaryResponse(int questsReady, int newAchievements, EventsResponse events) {
    }

    public record FeatRankResponse(int rank, UUID playerId, String name, TribeRef tribe, long value, boolean me) {
    }

    public record TribeFeatRankResponse(int rank, UUID tribeId, String name, String tag, long value, boolean mine) {
    }

    /** Lists keyed by category: ATTACK, DEFENSE, LOOT, CONQUESTS. */
    public record FeatRankingResponse(
            String period,
            LocalDate weekStart,
            Map<String, List<FeatRankResponse>> players,
            Map<String, FeatRankResponse> me,
            Map<String, List<TribeFeatRankResponse>> tribes
    ) {
    }
}
