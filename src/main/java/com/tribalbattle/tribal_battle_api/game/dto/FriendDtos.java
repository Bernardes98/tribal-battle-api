package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class FriendDtos {

    private FriendDtos() {
    }

    /**
     * A friend, or the other player of a request. {@code online} and {@code lastSeenAt} are only
     * filled for accepted friends.
     */
    public record Friend(
            UUID id,
            UUID playerId,
            String name,
            String tribeTag,
            UUID tribeId,
            long points,
            int villages,
            boolean online,
            Instant lastSeenAt,
            Instant since
    ) {
    }

    public record FriendsResponse(int online, List<Friend> friends, List<Friend> received, List<Friend> sent) {
    }

    public record AddFriendRequest(@NotBlank String playerName) {
    }

    /** How the viewer and another player are linked, for the profile page. */
    public record FriendStatus(String status, UUID requestId) {
    }
}
