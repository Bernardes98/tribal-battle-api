package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PollDtos {

    private PollDtos() {
    }

    /** {@code voters} is empty on a secret poll. */
    public record PollOption(UUID id, String text, int votes, boolean mine, List<String> voters) {
    }

    public record Poll(
            UUID id,
            String question,
            String createdBy,
            Instant createdAt,
            Instant closesAt,
            Instant endedAt,
            boolean open,
            boolean multiple,
            boolean secret,
            int voters,
            List<PollOption> options,
            boolean canClose
    ) {
    }

    /** {@code waiting}: open polls the viewer has not voted on yet. */
    public record PollsResponse(boolean canCreate, int waiting, List<Poll> polls) {
    }

    public record CreatePollRequest(
            @NotNull @Size(min = 3, max = 200) String question,
            @NotNull @Size(min = 2, max = 6) List<String> options,
            Boolean multiple,
            Boolean secret,
            Integer hours
    ) {
    }

    public record VoteRequest(@NotNull List<UUID> optionIds) {
    }
}
