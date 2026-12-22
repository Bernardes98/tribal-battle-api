package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The "what to do now" summary for a player coming back after a while away. */
public final class WelcomeDtos {

    private WelcomeDtos() {
    }

    /**
     * One thing worth doing now. {@code kind}: ATTACKS (coming in), LOST (defenses lost while away),
     * REPORTS (unread), IDLE (village with an empty build queue), FULL (warehouse almost full),
     * QUESTS (rewards to claim), DAILY (chest to open). {@code villageId} points at the village, when
     * there is one.
     */
    public record Todo(String kind, long count, UUID villageId, String villageName) {
    }

    /** {@code show}: away long enough for the summary to be worth showing. */
    public record WelcomeResponse(boolean show, Instant lastVisitAt, long awayHours, long defensesWon, long defensesLost,
                                  long attacksMade, List<Todo> todos) {
    }
}
