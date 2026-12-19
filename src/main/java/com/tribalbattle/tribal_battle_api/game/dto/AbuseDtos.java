package com.tribalbattle.tribal_battle_api.game.dto;

public final class AbuseDtos {

    private AbuseDtos() {
    }

    /**
     * @param kind      MESSAGE, TRIBE_CHAT, FORUM_POST or PROFILE
     * @param contentId id of the message, chat line or post; the player's id for PROFILE
     * @param reason    OFFENSE, SPAM, CHEATING or OTHER
     */
    public record AbuseReportRequest(String kind, String contentId, String reason, String details) {
    }

    public record AbuseReportCreated(String message) {
    }
}
