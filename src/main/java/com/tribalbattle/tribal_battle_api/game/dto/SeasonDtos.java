package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SeasonDtos {

    private SeasonDtos() {
    }

    /** A place in a season's classification and the frame it gives, or null when it gives none. */
    public record SeasonPlayer(int place, UUID playerId, String name, String tribeTag, long points, String tier) {
    }

    public record SeasonTribe(int place, UUID tribeId, String tag, String name, long points, long members, String tier) {
    }

    /** A player of the frozen final classification, with the account it belongs to. */
    public record FinalPlayer(SeasonPlayer row, UUID userId, UUID tribeId) {
    }

    /** The classification of a season as it ended; kept so later changes never move it. */
    public record FinalStandings(List<FinalPlayer> players, List<SeasonTribe> tribes) {
    }

    /** What the frames are given for. */
    public record SeasonPrize(String kind, String tier, String rule) {
    }

    /**
     * The classification of a season world, live until it ends and final after.
     *
     * @param me     the viewer's place, or null when they have no village there
     * @param myTribe the viewer's tribe place, or null
     */
    public record SeasonResponse(UUID worldId, String worldName, int season, Instant startedAt, Instant endsAt,
                                 Instant endedAt, Instant serverTime, List<SeasonPlayer> players,
                                 List<SeasonTribe> tribes, SeasonPlayer me, SeasonTribe myTribe,
                                 List<SeasonPrize> prizes) {
    }

    public record RewardResponse(UUID id, String kind, String tier, int season, UUID worldId, String worldName,
                                 int place, String playerName, String tribeTag, Instant earnedAt) {
    }

    /** A season world still running. */
    public record OpenSeason(UUID worldId, String name, int season, Instant endsAt, boolean joined) {
    }

    public record AccountSeasonsResponse(List<RewardResponse> rewards, UUID profileFrameId, UUID crestFrameId,
                                         List<OpenSeason> open) {
    }

    /** Null removes the frame. */
    public record FramesRequest(UUID profileFrameId, UUID crestFrameId) {
    }

    /** A frame as other players see it. */
    public record Frame(String tier, int season, String worldName, int place) {
    }

    public record Frames(Frame profile, Frame crest) {
        public static final Frames NONE = new Frames(null, null);
    }
}
