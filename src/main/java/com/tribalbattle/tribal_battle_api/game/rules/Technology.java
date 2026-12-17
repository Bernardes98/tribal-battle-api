package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Research that a village keeps forever once finished.
 *
 * <p>Forge research unlocks units and sharpens weapons and armour; it needs the
 * Forge at a given level. Village research is a small tree of economic bonuses
 * that needs the Clan Hall at a given level.</p>
 *
 * <p>Costs and times grow geometrically: {@code base * growth^(level - 1)}.</p>
 */
public enum Technology {

    //                category          label                         unit                 max building lvl step  prereq     wood stone iron costG  secs  timeG
    UNIT_SWORDSMAN(  Category.FORGE,   "Treino de Espadachins",      UnitType.SWORDSMAN,  1,  1, 0,  null,      300,  250,  400, 1.0,  1200, 1.0),
    UNIT_RAIDER(     Category.FORGE,   "Treino de Saqueadores",      UnitType.RAIDER,     1,  1, 0,  null,      300,  200,  300, 1.0,  1200, 1.0),
    UNIT_SCOUT(      Category.FORGE,   "Ofício de Batedores",        UnitType.SCOUT,      1,  1, 0,  null,      250,  300,  200, 1.0,   900, 1.0),
    UNIT_ARCHER(     Category.FORGE,   "Arcos de Teixo",             UnitType.ARCHER,     1,  3, 0,  null,      500,  400,  600, 1.0,  2400, 1.0),
    UNIT_RIDER(      Category.FORGE,   "Selas de Guerra",            UnitType.RIDER,      1,  5, 0,  null,      900,  800, 1100, 1.0,  3600, 1.0),
    UNIT_RAM(        Category.FORGE,   "Carpintaria de Cerco",       UnitType.RAM,        1,  5, 0,  null,      800, 1000,  700, 1.0,  3600, 1.0),
    UNIT_TREBUCHET(  Category.FORGE,   "Contrapesos de Trabuco",     UnitType.TREBUCHET,  1, 10, 0,  null,     2000, 2500, 1500, 1.0,  7200, 1.0),
    UNIT_WARDEN(     Category.FORGE,   "Armaduras de Guardião",      UnitType.WARDEN,     1, 12, 0,  null,     3000, 2500, 4000, 1.0,  9000, 1.0),
    ARMS(            Category.FORGE,   "Lâminas Temperadas",         null,                5,  2, 2,  null,      600,  500,  900, 1.6,  3000, 1.4),
    ARMOR(           Category.FORGE,   "Escudos Reforçados",         null,                5,  2, 2,  null,      500,  700,  800, 1.6,  3000, 1.4),
    HARVEST(         Category.VILLAGE, "Rotação de Culturas",        null,                3,  3, 5,  null,      400,  400,  300, 2.0,  1800, 1.6),
    GRANARY(         Category.VILLAGE, "Celeiros Selados",           null,                3,  5, 5,  "HARVEST", 500,  600,  300, 2.0,  2400, 1.6),
    ROADS(           Category.VILLAGE, "Estradas de Pedra",          null,                3,  6, 5,  "HARVEST", 600,  800,  400, 2.0,  2700, 1.6),
    CARPENTRY(       Category.VILLAGE, "Guilda dos Mestres",         null,                3,  8, 4,  "GRANARY", 800,  700,  600, 2.0,  3600, 1.6);

    public enum Category {
        FORGE(BuildingType.FORGE),
        VILLAGE(BuildingType.HALL);

        private final BuildingType building;

        Category(BuildingType building) {
            this.building = building;
        }

        public BuildingType building() {
            return building;
        }
    }

    /** Bonus per level of each upgrade. */
    public static final double ARMS_PER_LEVEL = 0.05;
    public static final double ARMOR_PER_LEVEL = 0.05;
    public static final double HARVEST_PER_LEVEL = 0.10;
    public static final double GRANARY_PER_LEVEL = 0.15;
    public static final double ROADS_PER_LEVEL = 0.08;
    public static final double CARPENTRY_PER_LEVEL = 0.06;

    private final Category category;
    private final String label;
    private final UnitType unit;
    private final int maxLevel;
    private final int baseBuildingLevel;
    private final int buildingLevelStep;
    private final String prerequisite;
    private final long baseWood;
    private final long baseStone;
    private final long baseIron;
    private final double costGrowth;
    private final int baseSeconds;
    private final double timeGrowth;

    Technology(
            Category category,
            String label,
            UnitType unit,
            int maxLevel,
            int baseBuildingLevel,
            int buildingLevelStep,
            String prerequisite,
            long baseWood,
            long baseStone,
            long baseIron,
            double costGrowth,
            int baseSeconds,
            double timeGrowth
    ) {
        this.category = category;
        this.label = label;
        this.unit = unit;
        this.maxLevel = maxLevel;
        this.baseBuildingLevel = baseBuildingLevel;
        this.buildingLevelStep = buildingLevelStep;
        this.prerequisite = prerequisite;
        this.baseWood = baseWood;
        this.baseStone = baseStone;
        this.baseIron = baseIron;
        this.costGrowth = costGrowth;
        this.baseSeconds = baseSeconds;
        this.timeGrowth = timeGrowth;
    }

    public Category category() {
        return category;
    }

    public String label() {
        return label;
    }

    /** Unit unlocked by this research, or null for upgrades. */
    public UnitType unit() {
        return unit;
    }

    public int maxLevel() {
        return maxLevel;
    }

    public BuildingType building() {
        return category.building();
    }

    /** Level of the Forge (or Hall) needed to research {@code level}. */
    public int requiredBuildingLevel(int level) {
        return baseBuildingLevel + buildingLevelStep * (level - 1);
    }

    /** Research that must have at least level 1 first, or null. */
    public Technology prerequisite() {
        return prerequisite == null ? null : Technology.valueOf(prerequisite);
    }

    public Resources costFor(int level) {
        double factor = Math.pow(costGrowth, level - 1);
        return new Resources(
                Math.round(baseWood * factor),
                Math.round(baseStone * factor),
                Math.round(baseIron * factor)
        );
    }

    /** Research time in seconds for a level at a world speed. */
    public long secondsFor(int level, double worldSpeed) {
        return Math.max(1, Math.round(baseSeconds * Math.pow(timeGrowth, level - 1) / worldSpeed));
    }

    /** Human-readable effect of one level. */
    public String description() {
        if (unit != null) {
            return "Libera o recrutamento de " + unit.label() + ".";
        }
        return switch (this) {
            case ARMS -> "+5% de ataque das tropas que partem desta aldeia, por nível.";
            case ARMOR -> "+5% de defesa das tropas que defendem esta aldeia, por nível.";
            case HARVEST -> "+10% de produção de madeira, argila e ferro, por nível.";
            case GRANARY -> "+15% de capacidade do armazém, por nível.";
            case ROADS -> "Tropas desta aldeia marcham 8% mais rápido, por nível.";
            case CARPENTRY -> "Construções 6% mais rápidas, por nível.";
            default -> "";
        };
    }

    /** The research that unlocks a unit, or null when the unit needs none. */
    public static Technology forUnit(UnitType unit) {
        for (Technology technology : values()) {
            if (technology.unit == unit) {
                return technology;
            }
        }
        return null;
    }
}
