package com.tribalbattle.tribal_battle_api.game.dto;

import java.util.List;
import java.util.UUID;

public final class ContinentDtos {

    private ContinentDtos() {
    }

    /** A tribe's part of a continent: the points of its members' villages there. */
    public record TribeShare(UUID tribeId, String tag, String name, long points, long villages, int percent) {
    }

    public record PlayerShare(UUID playerId, String name, long points, long villages) {
    }

    /**
     * @param tribes the three tribes with most points there, the first one dominates
     * @param percent of the points of player villages, rounded down
     */
    public record ContinentResponse(String label, int number, int minX, int minY, long villages, long barbarians,
                                    long players, long points, List<TribeShare> tribes, PlayerShare topPlayer,
                                    boolean mine, String myTribeShare) {
    }

    public record ContinentsResponse(int size, String myContinent, List<ContinentResponse> continents) {
    }
}
