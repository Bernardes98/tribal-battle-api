package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class SitterDtos {

    private SitterDtos() {
    }

    public record SitterRequest(String name) {
    }

    /** Who plays this account while the owner is away. */
    public record SitterInfo(UUID playerId, String name, Instant since) {
    }

    /** An account this player may play as its sitter. */
    public record SittingInfo(UUID ownerPlayerId, String ownerName, Instant since, long villages) {
    }

    public record SitLogEntry(String sitterName, String action, Instant at) {
    }

    public record SitterOverview(
            SitterInfo sitter,
            List<SittingInfo> sitting,
            List<SitLogEntry> log,
            int maxAccounts
    ) {
    }
}
