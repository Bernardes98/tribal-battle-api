package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Tribes recruiting and the applications to join them. */
public final class ApplicationDtos {

    private ApplicationDtos() {
    }

    public record RecruitingRequest(boolean recruiting, @Size(max = 300) String text) {
    }

    public record ApplyRequest(@Size(max = 500) String message) {
    }

    public record DecisionRequest(@Size(max = 200) String answer) {
    }

    public record RecruitingTribe(
            UUID id,
            String name,
            String tag,
            String text,
            long members,
            int maxMembers,
            long points,
            int rank,
            /** Your pending application to this tribe, if any. */
            UUID myApplicationId,
            /** The tribe's crest. */
            ProfileDtos.CrestDto crest
    ) {
    }

    /** An application as its author sees it. */
    public record MyApplication(
            UUID id,
            TribeDtos.TribeRef tribe,
            String message,
            String status,
            String answer,
            String decidedBy,
            Instant createdAt,
            Instant decidedAt
    ) {
    }

    public record RecruitingResponse(
            /** True when you already have a tribe: applying is not possible. */
            boolean inTribe,
            int maxPending,
            List<RecruitingTribe> tribes,
            List<MyApplication> applications
    ) {
    }

    /** An application as the tribe's leaders see it. */
    public record ApplicationResponse(
            UUID id,
            UUID playerId,
            String playerName,
            long points,
            long villages,
            int rank,
            String message,
            Instant createdAt
    ) {
    }

    public record TribeApplicationsResponse(
            boolean recruiting,
            String recruitText,
            List<ApplicationResponse> pending
    ) {
    }
}
