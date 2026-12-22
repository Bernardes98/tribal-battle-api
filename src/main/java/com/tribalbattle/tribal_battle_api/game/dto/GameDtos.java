package com.tribalbattle.tribal_battle_api.game.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Request and response payloads of the game API.
 */
public final class GameDtos {

    private GameDtos() {
    }

    // ---------------------------------------------------------- requests

    public record JoinWorldRequest(
            @Size(min = 2, max = 30) String playerName,
            @Size(max = 20) String inviteCode
    ) {
    }

    public record BuildRequest(
            @NotBlank String building
    ) {
    }

    public record RecruitRequest(
            @NotBlank String unit,
            @NotNull @Min(1) @Max(10_000) Integer amount
    ) {
    }

    public record RenameVillageRequest(
            @NotBlank @Size(min = 2, max = 40) String name
    ) {
    }

    public record SendCommandRequest(
            @NotNull java.util.UUID targetVillageId,
            @NotBlank String type,
            @NotNull Map<String, Integer> units,
            String trebuchetTarget
    ) {
    }

    // --------------------------------------------------------- responses

    public record ResourceAmounts(long wood, long stone, long iron) {
    }

    public record ProductionRates(double wood, double stone, double iron) {
    }

    public record WorldResponse(
            UUID id,
            String slug,
            String name,
            int size,
            double speed,
            double unitSpeed,
            long playerCount,
            boolean joined,
            /** Set when the world has ended by domination. */
            Instant endedAt,
            String winnerTribeTag,
            WorldRulesResponse rules,
            /** Season number, for a season world; null otherwise. */
            Integer season,
            /** When a season world closes. */
            Instant seasonEndsAt
    ) {
    }

    /** @param beginnerProtectionHours real hours a newcomer is protected for in this world */
    public record WorldRulesResponse(boolean hero, boolean night, boolean morale, boolean events,
                                     long beginnerProtectionHours, boolean privateWorld) {
    }

    public record VillageSummary(
            UUID id,
            String name,
            int x,
            int y,
            int points
    ) {
    }

    public record PlayerResponse(
            UUID id,
            UUID worldId,
            String name,
            int points,
            List<VillageSummary> villages,
            int tutorialStep
    ) {
    }

    /**
     * Population of the Farm: what is used out of the maximum, split into buildings (queued levels
     * included), troops (at home, away and in training) and wounded in the Healing House.
     */
    public record PopulationResponse(int used, int max, int buildings, int troops, int wounded) {

        public static PopulationResponse of(com.tribalbattle.tribal_battle_api.game.entity.GameVillage village) {
            int used = com.tribalbattle.tribal_battle_api.game.service.VillageEngine.populationUsed(village);
            int buildings = com.tribalbattle.tribal_battle_api.game.service.VillageEngine.populationOfBuildings(village);
            int wounded = com.tribalbattle.tribal_battle_api.game.service.VillageEngine.bedsUsed(village);
            return new PopulationResponse(used,
                    com.tribalbattle.tribal_battle_api.game.service.VillageEngine.populationCapacity(village),
                    buildings, used - buildings - wounded, wounded);
        }
    }

    public record NextLevelResponse(
            int level,
            ResourceAmounts cost,
            long buildSeconds,
            int population
    ) {
    }

    public record BuildingResponse(
            String type,
            String label,
            int level,
            int queuedLevel,
            int maxLevel,
            Map<String, Integer> missingRequirements,
            NextLevelResponse next,
            String blocker,
            List<EffectResponse> effects
    ) {
    }

    /** One number a building changes: its value now and after the next upgrade (null at max level). */
    public record EffectResponse(String key, String label, double current, Double next, String unit) {
    }

    public record BuildOrderResponse(
            UUID id,
            String building,
            String label,
            int targetLevel,
            Instant startedAt,
            Instant finishesAt
    ) {
    }

    public record UnitStockResponse(
            String type,
            String label,
            int amount
    ) {
    }

    public record RecruitOptionResponse(
            String type,
            String label,
            String queue,
            String building,
            int requiredLevel,
            boolean available,
            ResourceAmounts cost,
            int population,
            long millisPerUnit,
            int maxRecruitable,
            /** False while the unit still needs research in the Forge. */
            boolean researched,
            /** Gold coins asked for the next one (emissaries only). */
            int coinCost
    ) {
    }

    public record RecruitOrderResponse(
            UUID id,
            String unit,
            String label,
            String queue,
            int amount,
            int completed,
            long unitMillis,
            Instant startedAt,
            Instant finishesAt
    ) {
    }

    public record VillageResponse(
            UUID id,
            UUID worldId,
            String name,
            int x,
            int y,
            int points,
            Instant serverTime,
            /** End of the owner's beginner protection, or null. */
            Instant protectedUntil,
            ResourceAmounts resources,
            ProductionRates production,
            long storageCapacity,
            long hiddenCapacity,
            int loyalty,
            int coins,
            PopulationResponse population,
            List<BuildingResponse> buildings,
            List<BuildOrderResponse> buildQueue,
            List<UnitStockResponse> units,
            List<RecruitOptionResponse> recruitOptions,
            List<RecruitOrderResponse> recruitQueue,
            HospitalResponse hospital,
            TribeBonusResponse tribeBonus
    ) {
    }

    /** Tribe skill levels that help this village, and their bonuses as fractions (0.06 = +6%). */
    public record TribeBonusResponse(int harvestLevel, int defenseLevel, int attackLevel, double harvest, double defense, double attack) {
    }

    /** Healing House: beds (in population) and the wounded resting there. */
    public record HospitalResponse(int level, int beds, int used, List<WoundedResponse> wounded) {
    }

    public record WoundedResponse(String unit, String label, int amount, Instant healsAt) {
    }

    public record MapVillage(
            UUID id,
            String name,
            int x,
            int y,
            int points,
            UUID playerId,
            String playerName,
            /** OWN, PLAYER or BARBARIAN. */
            String owner,
            UUID tribeId,
            String tribeTag,
            /** Seen from the viewer's tribe: TRIBE, ALLY, NAP, ENEMY or null. */
            String relation,
            /** End of the owner's beginner protection, or null. */
            Instant protectedUntil,
            /** End of the owner's vacation in force now, or null. */
            Instant vacationUntil
    ) {
    }

    public record MapResponse(int centerX, int centerY, int radius, int worldSize, List<MapVillage> villages) {
    }

    public record VillageRefResponse(UUID id, String name, int x, int y, String playerName) {
    }

    /** Attacks coming at the villages of your tribe, soonest first. */
    public record TribeIncomingResponse(boolean inTribe, List<CommandResponse> attacks) {
    }

    public record CommandResponse(
            UUID id,
            String type,
            /** OUTGOING (own troops leaving or coming back) or INCOMING (foreign troops arriving). */
            String direction,
            VillageRefResponse source,
            VillageRefResponse target,
            Instant sentAt,
            Instant arrivesAt,
            /** Hidden (null) for incoming attacks. */
            Map<String, Integer> units,
            ResourceAmounts loot,
            boolean cancellable,
            /** Incoming attacks: when the target's Watchtower spots it (null without a tower). */
            Instant spottedAt,
            /** Incoming attacks: the unit setting its pace, once spotted. */
            String slowestUnit,
            /** Incoming attacks: the defenders' label, never shown to the attacker. */
            String label,
            String labelBy
    ) {
    }

    public record LabelRequest(String label) {
    }

    public record SupportResponse(
            UUID id,
            VillageRefResponse origin,
            VillageRefResponse host,
            Map<String, Integer> units
    ) {
    }

    public record MovementsResponse(
            List<CommandResponse> commands,
            List<SupportResponse> supportsHere,
            List<SupportResponse> supportsAway
    ) {
    }

    public record TravelPreviewResponse(
            double distance,
            long travelMillis,
            String slowestUnit,
            /** Attack multiplier from morale against this target (1 for barbarians). */
            double morale,
            /** The troops would arrive during the night bonus of a player's village. */
            boolean nightArrival
    ) {
    }

    /**
     * result: how the battle went for the reader. GREEN = won without losses, YELLOW = won with losses,
     * RED = lost; null for reports that are not battles. loot and lootCapacity: what an attack carried
     * home, null when it carried nothing back.
     */
    public record ReportSummary(UUID id, String kind, String title, Instant eventAt, boolean read, boolean starred,
                                String result, Long loot, Long lootCapacity, UUID villageId) {
    }

    /** Ids to delete, or to star / unstar. */
    public record ReportIdsRequest(List<UUID> ids) {
    }

    public record ReportStarRequest(boolean starred) {
    }

    public record ReportBulkResponse(int changed) {
    }

    public record ReportListResponse(long unread, List<ReportSummary> reports) {
    }

    /** previousId / nextId: the older and newer report around this one, in the list's order; null at the ends. */
    public record ReportResponse(UUID id, String kind, String title, Instant eventAt, Object payload, boolean starred,
                                 String result, UUID previousId, UUID nextId) {
    }

    // ------------------------------------------------------- static data

    public record BuildingDefinition(
            String type,
            String label,
            int maxLevel,
            int startLevel,
            Map<String, Integer> requirements
    ) {
    }

    public record UnitDefinition(
            String type,
            String label,
            String queue,
            String building,
            int requiredLevel,
            ResourceAmounts cost,
            int population,
            int attack,
            int defense,
            int defenseCavalry,
            int carry,
            int minutesPerField,
            int baseSeconds
    ) {
    }

    public record GameConfigResponse(
            int maxBuildQueue,
            int maxRecruitOrdersPerQueue,
            List<BuildingDefinition> buildings,
            List<UnitDefinition> units,
            NightRules night
    ) {
    }

    /** Night bonus and morale, the same in every world. Hours are in {@code zone}. */
    public record NightRules(String zone, int startHour, int endHour, double defenseFactor, double minMorale) {
    }

    /** Where the player is in the guided tutorial. */
    public record TutorialResponse(int step, boolean finished, ResourceAmounts reward) {
    }

    public record TutorialStepRequest(int step) {
    }

    /** One chest of the daily reward week. */
    public record DailyDayResponse(int day, ResourceAmounts resources, int coins) {
    }

    /**
     * Daily reward state: {@code day} is today's chest (1..7), {@code available} whether it is
     * still closed, {@code claimedDays} how many chests of this week were already opened.
     */
    public record DailyRewardResponse(
            int day,
            boolean available,
            int claimedDays,
            java.time.Instant nextResetAt,
            List<DailyDayResponse> week
    ) {
    }
}
