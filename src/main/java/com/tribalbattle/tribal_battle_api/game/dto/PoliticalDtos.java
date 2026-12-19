package com.tribalbattle.tribal_battle_api.game.dto;

import java.util.List;
import java.util.UUID;

public final class PoliticalDtos {

    private PoliticalDtos() {
    }

    /**
     * @param relation seen from your tribe: MINE, ALLY, NAP, ENEMY or null
     */
    public record TribeArea(UUID id, String tag, String name, long villages, long points, String relation,
                            ProfileDtos.CrestDto crest) {
    }

    /** A player village: {@code tribe} is its index in {@code tribes}, or -1 for a player without tribe. */
    public record PoliticalVillage(int x, int y, int tribe) {
    }

    /**
     * Every player village of the world with its tribe, for the world's political map.
     * Barbarian villages are left out. {@code tribes} is sorted by points, the largest first.
     */
    public record PoliticalResponse(int worldSize, List<TribeArea> tribes, List<PoliticalVillage> villages) {
    }
}
