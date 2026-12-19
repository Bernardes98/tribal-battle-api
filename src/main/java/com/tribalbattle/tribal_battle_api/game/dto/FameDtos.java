package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class FameDtos {

    private FameDtos() {
    }

    public record FameWinner(String tag, String name, ProfileDtos.CrestDto crest, List<String> members) {
    }

    public record FamePlayer(String name, String tribeTag, long points, long villages, ProfileDtos.CrestDto crest) {
    }

    public record FameTribe(String tag, String name, long points, long villages, long members, ProfileDtos.CrestDto crest) {
    }

    /** One line of a feat ranking: attack, defense, loot or conquests over the whole world. */
    public record FameFeat(String name, String tribeTag, long value) {
    }

    public record FameTotals(long players, long tribes, long villages, long conquests) {
    }

    public record FameEntry(UUID worldId, String worldName, Instant startedAt, Instant endedAt, long days,
                            FameWinner winner, List<FamePlayer> players, List<FameTribe> tribes,
                            List<FameFeat> attackers, List<FameFeat> defenders, List<FameFeat> looters,
                            List<FameFeat> conquerors, FameTotals totals,
                            /** The season number, for a season world; null otherwise (and in older entries). */
                            Integer season) {
    }

    public record HallOfFameResponse(List<FameEntry> worlds) {
    }
}
