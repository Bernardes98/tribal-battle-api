package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.Map;

/**
 * Buildings of a village with their own balancing curves.
 *
 * <p>Costs and times grow geometrically per level:
 * {@code base * growth^(level - 1)}.</p>
 */
public enum BuildingType {

    //            label              max start  wood stone iron costG  secs  timeG  pop  popG
    HALL(        "Salão do Clã",     20, 1,     90,  80,   70, 1.26,  75, 1.20,  5, 1.17),
    LUMBER_CAMP( "Serraria",         30, 1,     50,  60,   40, 1.25,  60, 1.19,  5, 1.155),
    QUARRY(      "Poço de Argila",   30, 1,     65,  50,   40, 1.27,  60, 1.19, 10, 1.14),
    IRON_MINE(   "Mina de Ferro",    30, 1,     75,  65,   70, 1.25,  72, 1.19, 10, 1.17),
    WAREHOUSE(   "Armazém",          30, 1,     60,  50,   40, 1.265, 60, 1.18,  0, 1.0),
    HOMESTEAD(   "Fazenda",          30, 1,     45,  40,   30, 1.30,  70, 1.19,  0, 1.0),
    HIDEOUT(     "Esconderijo",      10, 0,     50,  60,   50, 1.25,  50, 1.20,  2, 1.17),
    BARRACKS(    "Quartel",          25, 0,    200, 170,   90, 1.26, 150, 1.20,  7, 1.17),
    STABLE(      "Estrebaria",       20, 0,    270, 240,  260, 1.26, 300, 1.20,  8, 1.17),
    WORKSHOP(    "Engenharia",       15, 0,    300, 240,  260, 1.26, 450, 1.21,  8, 1.17),
    FORGE(       "Forja",            20, 0,    220, 180,  240, 1.26, 180, 1.20,  6, 1.17),
    PALISADE(    "Paliçada",         20, 0,     50, 100,   20, 1.26,  90, 1.20,  5, 1.17),
    MARKET(      "Mercado",          25, 0,    100, 100,  100, 1.26, 120, 1.19, 20, 1.17),
    SHRINE(      "Santuário",         1, 0,    800,  700,  600, 1.0, 1800, 1.0, 10, 1.0),
    HOSPITAL(    "Casa de Cura",     10, 0,    300,  400,  200, 1.3, 1200, 1.2, 8, 1.15),
    WATCHTOWER(  "Torre de Vigia",   20, 0,    600,  800,  500, 1.2, 1500, 1.2, 6, 1.15),
    COURT(       "Paço Real",         1, 0,  15000, 18000, 16000, 1.0, 5400, 1.0, 80, 1.0);

    private final String label;
    private final int maxLevel;
    private final int startLevel;
    private final long baseWood;
    private final long baseStone;
    private final long baseIron;
    private final double costGrowth;
    private final int baseSeconds;
    private final double timeGrowth;
    private final int basePopulation;
    private final double populationGrowth;

    BuildingType(
            String label,
            int maxLevel,
            int startLevel,
            long baseWood,
            long baseStone,
            long baseIron,
            double costGrowth,
            int baseSeconds,
            double timeGrowth,
            int basePopulation,
            double populationGrowth
    ) {
        this.label = label;
        this.maxLevel = maxLevel;
        this.startLevel = startLevel;
        this.baseWood = baseWood;
        this.baseStone = baseStone;
        this.baseIron = baseIron;
        this.costGrowth = costGrowth;
        this.baseSeconds = baseSeconds;
        this.timeGrowth = timeGrowth;
        this.basePopulation = basePopulation;
        this.populationGrowth = populationGrowth;
    }

    public String label() {
        return label;
    }

    public int maxLevel() {
        return maxLevel;
    }

    public int startLevel() {
        return startLevel;
    }

    /**
     * Buildings that must reach a level before this one can be built.
     */
    public Map<BuildingType, Integer> requirements() {
        return switch (this) {
            case BARRACKS -> Map.of(HALL, 3);
            case STABLE -> Map.of(HALL, 8, BARRACKS, 5);
            case WORKSHOP -> Map.of(HALL, 10, BARRACKS, 8);
            case PALISADE -> Map.of(BARRACKS, 1);
            case FORGE -> Map.of(HALL, 5, BARRACKS, 1);
            case SHRINE -> Map.of(HALL, 3);
            case HOSPITAL -> Map.of(HALL, 5, BARRACKS, 1);
            case WATCHTOWER -> Map.of(HALL, 5, PALISADE, 1);
            case MARKET -> Map.of(HALL, 3, WAREHOUSE, 2);
            case HIDEOUT -> Map.of(HALL, 2);
            case COURT -> Map.of(HALL, 15, BARRACKS, 10, MARKET, 5);
            default -> Map.of();
        };
    }

    /**
     * Cost of upgrading from {@code level - 1} to {@code level}.
     */
    public Resources costFor(int level) {
        double factor = Math.pow(costGrowth, level - 1);
        return new Resources(
                Math.round(baseWood * factor),
                Math.round(baseStone * factor),
                Math.round(baseIron * factor)
        );
    }

    /**
     * Base construction seconds for a level, before the hall bonus and world speed.
     */
    public double baseSecondsFor(int level) {
        return baseSeconds * Math.pow(timeGrowth, level - 1);
    }

    /**
     * Total population occupied by the building at {@code level}.
     */
    public int populationAt(int level) {
        if (level <= 0 || basePopulation == 0) {
            return 0;
        }
        return (int) Math.round(basePopulation * Math.pow(populationGrowth, level - 1));
    }

    /**
     * Points the building is worth at {@code level}.
     */
    public int pointsAt(int level) {
        if (level <= 0) {
            return 0;
        }
        int base = switch (this) {
            case HALL -> 10;
            case COURT -> 500;
            case SHRINE -> 40;
            case BARRACKS, STABLE, WORKSHOP -> 8;
            case MARKET, PALISADE, FORGE, HOSPITAL, WATCHTOWER -> 6;
            case HIDEOUT -> 3;
            default -> 5;
        };
        return (int) Math.round(base * Math.pow(1.2, level - 1));
    }
}
