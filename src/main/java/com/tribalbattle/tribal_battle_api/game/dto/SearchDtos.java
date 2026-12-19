package com.tribalbattle.tribal_battle_api.game.dto;

import java.util.List;
import java.util.UUID;

/** One search box for players, tribes and villages of a world. */
public final class SearchDtos {

    private SearchDtos() {
    }

    public record PlayerHit(UUID id, String name, String tribeTag, UUID tribeId, long points, int villages) {
    }

    public record TribeHit(UUID id, String name, String tag, ProfileDtos.CrestDto crest, int members) {
    }

    public record VillageHit(UUID id, String name, int x, int y, int points, UUID playerId, String playerName, String tribeTag) {
    }

    /** {@code x}/{@code y} are set when the query was read as coordinates. */
    public record SearchResponse(String query, Integer x, Integer y, List<PlayerHit> players, List<TribeHit> tribes, List<VillageHit> villages) {
    }
}
