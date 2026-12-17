package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Economy formulas that depend on building levels and world speed.
 */
public final class GameFormulas {

    public static final long STARTING_RESOURCES = 500;
    public static final int MAX_BUILD_QUEUE = 3;
    public static final int MAX_RECRUIT_ORDERS_PER_QUEUE = 5;
    public static final double CANCEL_REFUND_RATE = 0.9;

    private static final double LEVEL_ZERO_PRODUCTION = 5;

    public static final double MAX_LOYALTY = 100;
    public static final double LOYALTY_REGEN_PER_HOUR = 1;
    public static final double LOYALTY_AFTER_CONQUEST = 25;

    /** Share of the units lost in battle that reach the Healing House wounded. */
    public static final double WOUNDED_SHARE = 0.2;
    /** Beds per level of the Healing House, counted in population. */
    public static final int BEDS_PER_LEVEL = 150;
    /** Time to heal at world speed 1. */
    public static final java.time.Duration HEAL_TIME = java.time.Duration.ofHours(3);

    public static int hospitalBeds(int level) {
        return Math.max(0, level) * BEDS_PER_LEVEL;
    }

    /** Fields around the village where the Watchtower spots incoming attacks (0 without one). */
    public static int watchtowerRadius(int level) {
        return level <= 0 ? 0 : level + 1;
    }

    /**
     * When an attack moving in a straight line from {@code sentAt} to {@code arrivesAt} over
     * {@code distance} fields comes within {@code radius} fields of its target.
     */
    public static java.time.Instant spottedAt(java.time.Instant sentAt, java.time.Instant arrivesAt, double distance, int radius) {
        if (radius <= 0) {
            return null;
        }
        if (distance <= radius) {
            return sentAt;
        }
        long travel = java.time.Duration.between(sentAt, arrivesAt).toMillis();
        return arrivesAt.minusMillis(Math.round(travel * (radius / distance)));
    }

    /** The unit that sets a group's pace: the one with the most minutes per field. */
    public static UnitType slowestUnit(java.util.Map<UnitType, Integer> units) {
        return units.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .map(java.util.Map.Entry::getKey)
                .max(java.util.Comparator.comparingInt(UnitType::minutesPerField))
                .orElse(null);
    }
    public static final int EMISSARY_MIN_DROP = 20;
    public static final int EMISSARY_MAX_DROP = 35;
    /** Emissaries refuse to travel further than this many fields. */
    public static final double EMISSARY_MAX_DISTANCE = 70;

    /** Resources the Royal Court melts into one gold coin. */
    public static final Resources COIN_COST = new Resources(12000, 14000, 11000);
    /** Merchants needed to carry one coin. */
    public static final int MERCHANTS_PER_COIN = 1;

    private GameFormulas() {
    }

    /** Resources per hour produced by a resource building at a level. */
    public static double productionPerHour(int level, double worldSpeed) {
        double base = level <= 0
                ? LEVEL_ZERO_PRODUCTION
                : Math.round(28 * Math.pow(1.163, level - 1));
        return base * worldSpeed;
    }

    /** Maximum amount of each resource the warehouse holds. */
    public static long storageCapacity(int warehouseLevel) {
        int level = Math.max(1, warehouseLevel);
        return Math.round(1000 * Math.pow(1.229, level - 1));
    }

    /** Maximum population supported by the homestead. */
    public static int populationCapacity(int homesteadLevel) {
        int level = Math.max(1, homesteadLevel);
        return (int) Math.round(220 * Math.pow(1.172, level - 1));
    }

    /** Amount of each resource hidden from raiders. */
    public static long hiddenCapacity(int hideoutLevel) {
        if (hideoutLevel <= 0) {
            return 0;
        }
        return Math.round(150 * Math.pow(1.33, hideoutLevel - 1));
    }

    /**
     * Coins for the next emissary: one, plus one for every emissary the player already
     * has (alive or in training) and every village beyond the first.
     */
    public static int emissaryCoins(int emissariesOwned, int villagesOwned) {
        return 1 + Math.max(0, emissariesOwned) + Math.max(0, villagesOwned - 1);
    }

    /** Construction time in seconds, after hall bonus and world speed. */
    public static long buildSeconds(BuildingType building, int targetLevel, int hallLevel, double worldSpeed) {
        double seconds = building.baseSecondsFor(targetLevel)
                * Math.pow(0.955, hallLevel)
                / worldSpeed;
        return Math.max(1, Math.round(seconds));
    }

    /** Recruitment time of one unit in milliseconds. */
    public static long recruitMillisPerUnit(UnitType unit, int buildingLevel, double worldSpeed) {
        double seconds = unit.baseSeconds()
                * Math.pow(0.94, Math.max(0, buildingLevel - 1))
                / worldSpeed;
        return Math.max(1000, Math.round(seconds * 1000));
    }
}
