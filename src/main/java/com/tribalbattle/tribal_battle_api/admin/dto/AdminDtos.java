package com.tribalbattle.tribal_battle_api.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class AdminDtos {

    private AdminDtos() {
    }

    public record AdminOverview(long users, long players, long bannedUsers, long openReports, long clientErrors, List<AdminWorld> worlds) {
    }

    public record AdminWorld(UUID id, String name, String slug, double speed, double unitSpeed, int size, long players,
                             Instant createdAt, Instant endedAt, String winnerTag,
                             com.tribalbattle.tribal_battle_api.game.dto.GameDtos.WorldRulesResponse rules, String inviteCode,
                             Integer season, Instant seasonEndsAt) {
    }

    /**
     * Rules left out keep the usual game: hero, night, morale and events on, the server's protection.
     *
     * @param beginnerProtectionHours 0 for none; null for the server's setting
     * @param privateWorld only who has the invitation link can join
     */
    public record CreateWorldRequest(String name, Double speed, Double unitSpeed, Integer size,
                                     Boolean hero, Boolean night, Boolean morale, Boolean events,
                                     Integer beginnerProtectionHours, Boolean privateWorld,
                                     /** Days a season world lasts (3 to 90); null for a normal world. */
                                     Integer seasonDays) {
    }

    public record AdminUserPlayer(UUID playerId, UUID worldId, String worldName, String name, long points, long villages) {
    }

    public record AdminUser(UUID id, String email, String displayName, Instant createdAt, Instant bannedUntil,
                            String banReason, boolean admin, long reportsAgainst, List<AdminUserPlayer> players) {
    }

    /** @param days how long; null or 0 bans for good */
    public record BanRequest(Integer days, String reason) {
    }

    public record LinkedPlayer(UUID playerId, String name, UUID userId, String email, String displayName, long points,
                               Instant bannedUntil) {
    }

    /** Accounts of one world that look like the same person, and why. */
    public record LinkGroup(List<String> reasons, List<LinkedPlayer> players) {
    }

    public record LinksResponse(UUID worldId, String worldName, int networkDays, List<LinkGroup> groups) {
    }

    public record ReportPlayer(UUID playerId, String name, UUID userId, String email, Instant bannedUntil, long reportsAgainst) {
    }

    public record AdminReport(UUID id, UUID worldId, String worldName, String kind, String reason, String details,
                              String excerpt, String status, String resolution, Instant createdAt, Instant resolvedAt,
                              ReportPlayer reporter, ReportPlayer target) {
    }

    /**
     * @param action        RESOLVE (something was wrong) or DISMISS (nothing to do)
     * @param removeContent hide the reported text
     * @param banDays       ban the reported account: null no ban, 0 for good, otherwise days
     */
    public record ResolveReportRequest(String action, Boolean removeContent, Integer banDays, String note) {
    }

    public record WordsRequest(List<String> words) {
    }

    public record WordsResponse(List<String> words) {
    }
}
