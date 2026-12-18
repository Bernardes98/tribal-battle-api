package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class WorldStatsDtos {

    private WorldStatsDtos() {
    }

    public record Overview(String worldName, Instant createdAt, long ageDays, long players, long tribes, long playersInTribes,
                           long villages, long barbarianVillages, long totalPoints, long averagePoints,
                           long conquests24h, long conquests7d) {
    }

    /** One day of the world: points and villages of every player summed (snapshot), and conquests that day. */
    public record Day(LocalDate day, long points, long villages, long players, long conquests) {
    }

    public record Conqueror(UUID id, String name, String tribeTag, long conquests, long pointsTaken) {
    }

    public record TribeConqueror(UUID id, String tag, long conquests, long gained, long lost) {
    }

    public record BiggestVillage(UUID id, String name, int x, int y, int points, UUID ownerId, String ownerName) {
    }

    public record ContinentShare(String label, long villages, long players, long points) {
    }

    public record WorldStatsResponse(Overview overview, List<Day> days, List<Conqueror> conquerors,
                                     List<TribeConqueror> tribes, BiggestVillage biggestVillage,
                                     List<ContinentShare> continents, int windowDays) {
    }
}
