package com.tribalbattle.tribal_battle_api.game.dto;

import java.util.List;
import java.util.UUID;

/** Reactions and quotes shared by the tribe chat and the tribe forum. */
public final class SocialDtos {

    private SocialDtos() {
    }

    /** The themed reactions: SWORD, SHIELD, CROWN, FIRE, LAUGH, TOAST. */
    public static final List<String> REACTIONS = List.of("SWORD", "SHIELD", "CROWN", "FIRE", "LAUGH", "TOAST");

    public record ReactionCount(String code, int count, boolean mine, List<String> who) {
    }

    /** The message quoted above a reply: its author and the start of its text. */
    public record QuoteRef(String id, String author, String excerpt) {
    }

    /** {@code target} is {@code CHAT:<line id>} or {@code FORUM:<post id>}. */
    public record ReactRequest(String target, String code) {
    }

    public record ReactResponse(String target, List<ReactionCount> reactions) {
    }
}
