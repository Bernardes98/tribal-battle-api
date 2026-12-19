package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What the public front page shows, to anyone, without an account. */
public final class PublicDtos {

    private PublicDtos() {
    }

    public record PublicWorld(
            UUID id,
            String name,
            double speed,
            int size,
            long players,
            long tribes,
            Instant startedAt,
            long days,
            Instant endedAt,
            String winnerTribeTag
    ) {
    }

    public record PublicWinner(String worldName, Instant endedAt, long days, FameDtos.FameWinner winner) {
    }

    /**
     * @param featuredWorldId the open world with the most players, whose ranking is shown
     */
    public record PublicOverview(
            long accounts,
            long activePlayers,
            List<PublicWorld> worlds,
            UUID featuredWorldId,
            List<TribeDtos.PlayerRankResponse> topPlayers,
            List<TribeDtos.TribeRankResponse> topTribes,
            List<PublicWinner> winners
    ) {
    }

    public record PublicRanking(UUID worldId, String worldName,
                                List<TribeDtos.PlayerRankResponse> players,
                                List<TribeDtos.TribeRankResponse> tribes) {
    }
}
