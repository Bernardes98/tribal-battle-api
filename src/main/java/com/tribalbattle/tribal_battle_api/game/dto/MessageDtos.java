package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Private messages and tribe forum payloads.
 */
public final class MessageDtos {

    private MessageDtos() {
    }

    public record NewThreadRequest(
            @NotEmpty @Size(max = 20) List<@NotBlank String> to,
            @NotBlank @Size(max = 100) String subject,
            @NotBlank @Size(max = 5000) String body
    ) {
    }

    public record CircularRequest(
            @NotBlank @Size(max = 100) String subject,
            @NotBlank @Size(max = 5000) String body
    ) {
    }

    public record BlockRequest(@NotBlank @Size(max = 40) String name) {
    }

    public record BlockedPlayer(UUID id, String name, Instant blockedAt) {
    }

    public record BlockListResponse(int limit, List<BlockedPlayer> players) {
    }

    public record ReplyRequest(
            @NotBlank @Size(max = 5000) String body,
            /** Forum only: the post this one quotes. */
            UUID quoteId
    ) {
    }

    public record NewTopicRequest(
            @NotBlank @Size(max = 100) String title,
            @NotBlank @Size(max = 5000) String body
    ) {
    }

    public record PlayerRef(UUID id, String name) {
    }

    public record ThreadSummary(
            UUID id,
            String subject,
            List<PlayerRef> participants,
            Instant lastMessageAt,
            boolean unread,
            /** A tribe circular, sent by a leader to every member. */
            boolean circular,
            String tribeTag
    ) {
    }

    public record ThreadListResponse(long unread, List<ThreadSummary> threads) {
    }

    public record MessageResponse(UUID id, PlayerRef author, String body, Instant createdAt,
                                  /** Forum only: the quoted post, or null. */
                                  SocialDtos.QuoteRef quote,
                                  /** Forum only: reactions; empty in private messages. */
                                  List<SocialDtos.ReactionCount> reactions) {
        public MessageResponse(UUID id, PlayerRef author, String body, Instant createdAt) {
            this(id, author, body, createdAt, null, List.of());
        }
    }

    public record ThreadResponse(
            UUID id,
            String subject,
            List<PlayerRef> participants,
            List<MessageResponse> messages,
            boolean circular,
            String tribeTag,
            /** Circulars take no replies. */
            boolean canReply,
            /** Messages left out because their author is blocked by you. */
            int hiddenMessages
    ) {
    }

    public record UnreadResponse(long messages, long reports) {
    }

    public record TopicSummary(
            UUID id,
            String title,
            PlayerRef author,
            Instant createdAt,
            Instant lastPostAt,
            long posts
    ) {
    }

    public record TopicResponse(
            UUID id,
            UUID tribeId,
            String title,
            PlayerRef author,
            List<MessageResponse> posts,
            boolean canDelete
    ) {
    }
}
