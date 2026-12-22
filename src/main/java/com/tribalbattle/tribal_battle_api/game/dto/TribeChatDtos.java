package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TribeChatDtos {

    private TribeChatDtos() {
    }

    public record ChatPostRequest(@NotBlank @Size(max = 500) String body, Long quoteId) {
    }

    public record ChatMessageResponse(
            long id,
            /** Null for a system line. */
            UUID playerId,
            String playerName,
            String body,
            boolean system,
            boolean mine,
            Instant createdAt,
            /** The report shared with this line, or null. */
            SharedReportRef report,
            /** The line this one answers, or null. */
            SocialDtos.QuoteRef quote,
            List<SocialDtos.ReactionCount> reactions
    ) {
    }

    public record SharedReportRef(UUID id, String kind, String title) {
    }

    public record ShareReportRequest(@Size(max = 500) String comment) {
    }

    public record SharedReportResponse(
            UUID id,
            String kind,
            String title,
            Instant eventAt,
            Object payload,
            /** Null when that player has left the world. */
            String sharedBy,
            Instant sharedAt
    ) {
    }

    public record ChatResponse(
            /** False when you are in no tribe: the rest is empty. */
            boolean inTribe,
            UUID tribeId,
            String tribeTag,
            String tribeName,
            List<ChatMessageResponse> messages,
            long unread,
            /** Last line you have seen. */
            long readId
    ) {
    }

    public record ChatUnreadResponse(boolean inTribe, long unread) {
    }
}
