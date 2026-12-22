package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class TribeDtos {

    private TribeDtos() {
    }

    public record CreateTribeRequest(
            @NotBlank @Size(min = 3, max = 40) String name,
            @NotBlank @Pattern(regexp = "[A-Za-z0-9]{2,6}", message = "2 a 6 letras ou números") String tag,
            @Size(max = 2000) String description
    ) {
    }

    public record UpdateTribeRequest(@Size(max = 2000) String description) {
    }

    public record InviteRequest(@NotBlank @Size(max = 50) String playerName) {
    }

    public record RoleRequest(@NotBlank String role) {
    }

    public record RelationRequest(@NotBlank String type) {
    }

    public record TribeRef(UUID id, String name, String tag) {
    }

    public record MemberResponse(UUID playerId, String name, String role, long points, long villages, Instant joinedAt,
                                 ProfileDtos.CrestDto crest, String title, CargoRef cargo) {
    }

    /** The cargo a member holds, if any. */
    public record CargoRef(UUID id, String name) {
    }

    public record RelationResponse(TribeRef tribe, String type) {
    }

    public record InviteResponse(UUID id, TribeRef tribe, UUID playerId, String playerName, Instant createdAt) {
    }

    public record TribeResponse(
            UUID id,
            String name,
            String tag,
            String description,
            long points,
            List<MemberResponse> members,
            /** Only visible to members. */
            List<RelationResponse> relations,
            /** Only visible to leaders. */
            List<InviteResponse> invites,
            boolean member,
            boolean canManage,
            /** Open to applications. */
            boolean recruiting,
            String recruitText,
            /** Leaders only: applications waiting for an answer. */
            long pendingApplications,
            /** What the viewer may do in this tribe (TribePermission names); empty for outsiders. */
            List<String> permissions,
            ProfileDtos.CrestDto crest
    ) {
    }

    public record MyTribeResponse(TribeResponse tribe, String role, List<InviteResponse> invites) {
    }

    public record PlayerRankResponse(int rank, UUID playerId, String name, TribeRef tribe, long points, long villages, boolean me,
                                     ProfileDtos.CrestDto crest, String title) {
    }

    public record TribeRankResponse(int rank, UUID tribeId, String name, String tag, long points, long members, long villages, boolean mine,
                                    ProfileDtos.CrestDto crest) {
    }

    /**
     * @param continent the continent the ranking is limited to ("K45"), or null for the whole world
     * @param continents continents with at least one player village, for the filter
     */
    public record RankingResponse(List<PlayerRankResponse> players, List<TribeRankResponse> tribes,
                                  String continent, List<String> continents) {
    }

    public record PlayerProfileResponse(
            UUID id,
            String name,
            TribeRef tribe,
            int points,
            int rank,
            List<GameDtos.VillageSummary> villages,
            /** Points over the last days, oldest first; the last entry is today, live. */
            List<PointsDay> history,
            BattleTotals battle,
            ProfileDtos.CrestDto crest,
            String motto,
            String about,
            /** Title the player chose from their medals, or null. */
            String title,
            /** Podium places in the weekly feat rankings, newest first. */
            java.util.List<WeeklyAwardDtos.TrophyResponse> trophies,
            /** Latest villages the player took or lost. */
            java.util.List<ConquestDtos.ConquestResponse> conquests,
            /** True when this is the viewer's own profile. */
            boolean mine,
            /** True when the viewer blocked this player's messages. */
            boolean blocked,
            /** Season frames the player's account chose to show. */
            SeasonDtos.Frames frames,
            /** Whether the viewer and this player are friends, or asked to be. */
            FriendDtos.FriendStatus friend,
            /** Medal codes the player chose to show first, up to three. */
            java.util.List<String> featured
    ) {
    }

    public record PointsDay(java.time.LocalDate day, int points, int villages) {
    }

    /** Battle feats over the whole world: units defeated attacking and defending, loot and conquests. */
    public record BattleTotals(long attack, long defense, long loot, long conquests) {
    }
}
