package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class WorldEndDtos {

    private WorldEndDtos() {
    }

    public record TribeShare(UUID id, String name, String tag, long villages, double share) {
    }

    /**
     * Domination race of a world.
     *
     * @param targetShare     share of the players' villages a tribe must hold, e.g. 0.6
     * @param holdMillis      how long it must hold it, already divided by the world speed
     * @param minVillages     villages the tribe needs at least, so small worlds do not end at once
     * @param playerVillages  villages owned by players (barbarians do not count)
     * @param leader          tribe above the target, or null
     * @param leaderSince     when the leader reached the target
     * @param endsAt          when the world ends if the leader keeps the target
     */
    public record DominationResponse(
            double targetShare,
            long holdMillis,
            int minVillages,
            long playerVillages,
            List<TribeShare> tribes,
            TribeShare leader,
            Instant leaderSince,
            Instant endsAt,
            Instant endedAt,
            Winner winner,
            Instant serverTime
    ) {
    }

    public record Winner(UUID tribeId, String name, String tag, List<String> members) {
    }
}
