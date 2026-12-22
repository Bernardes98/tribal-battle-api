package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The public message wall on a player's profile. */
public final class WallDtos {

    private WallDtos() {
    }

    public record WallPost(UUID id, UUID authorId, String authorName, ProfileDtos.CrestDto authorCrest, String text,
                           Instant createdAt, boolean canDelete) {
    }

    /** {@code open} false: the owner closed the wall, and {@code posts} is empty. */
    public record WallResponse(boolean open, boolean canWrite, int maxLength, List<WallPost> posts) {
    }

    public record WallPostRequest(String text) {
    }
}
