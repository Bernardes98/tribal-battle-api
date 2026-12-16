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

    public record ReplyRequest(
            @NotBlank @Size(max = 5000) String body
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
            boolean unread
    ) {
    }

    public record ThreadListResponse(long unread, List<ThreadSummary> threads) {
    }

    public record MessageResponse(UUID id, PlayerRef author, String body, Instant createdAt) {
    }

    public record ThreadResponse(
            UUID id,
            String subject,
            List<PlayerRef> participants,
            List<MessageResponse> messages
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
