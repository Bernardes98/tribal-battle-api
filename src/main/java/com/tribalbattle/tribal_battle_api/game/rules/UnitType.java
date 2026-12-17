package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Recruitable units.
 *
 * <p>Speed is expressed in minutes per map field at world speed 1.</p>
 */
public enum UnitType {

    //          label                queue              reqLvl wood stone iron pop atk  def defCav carry  min/field secs
    LANCER(    "Lanceiro",           QueueType.INFANTRY,  1,   50,  30,  10,  1,  10,  15,  45,  25,  18,  120),
    SWORDSMAN( "Espadachim",         QueueType.INFANTRY,  2,   30,  30,  70,  1,  25,  50,  15,  15,  22,  160),
    RAIDER(    "Saqueador",          QueueType.INFANTRY,  3,   60,  30,  40,  1,  40,  10,   5,  10,  18,  140),
    ARCHER(    "Arqueiro",           QueueType.INFANTRY,  5,   80,  30,  60,  1,  15,  50,  40,  10,  18,  180),
    SCOUT(     "Batedor",            QueueType.CAVALRY,   1,   50,  50,  20,  2,   0,   2,   1,   0,   9,  120),
    RIDER(     "Cavaleiro",          QueueType.CAVALRY,   3,  125, 100, 250,  4, 130,  30,  40,  80,  10,  360),
    WARDEN(    "Guardião Montado",   QueueType.CAVALRY,  10,  200, 150, 600,  6, 150, 200,  80,  50,  11,  720),
    RAM(       "Aríete",             QueueType.SIEGE,     1,  300, 200, 200,  5,   2,  20,  50,   0,  30,  600),
    TREBUCHET( "Trabuco",            QueueType.SIEGE,     2,  320, 400, 100,  8, 100, 100,  50,   0,  30,  900),
    EMISSARY(  "Emissário",          QueueType.COURT,     1, 8000, 9000, 7000, 100, 30, 100, 50, 0, 35, 10800),
    HERO(      "Herói",              QueueType.SHRINE,    1,  400,  400,  400,  1, 150, 250, 400, 100, 10,  3600);

    private final String label;
    private final QueueType queue;
    private final int requiredLevel;
    private final Resources cost;
    private final int population;
    private final int attack;
    private final int defense;
    private final int defenseCavalry;
    private final int carry;
    private final int minutesPerField;
    private final int baseSeconds;

    UnitType(
            String label,
            QueueType queue,
            int requiredLevel,
            long wood,
            long stone,
            long iron,
            int population,
            int attack,
            int defense,
            int defenseCavalry,
            int carry,
            int minutesPerField,
            int baseSeconds
    ) {
        this.label = label;
        this.queue = queue;
        this.requiredLevel = requiredLevel;
        this.cost = new Resources(wood, stone, iron);
        this.population = population;
        this.attack = attack;
        this.defense = defense;
        this.defenseCavalry = defenseCavalry;
        this.carry = carry;
        this.minutesPerField = minutesPerField;
        this.baseSeconds = baseSeconds;
    }

    public String label() {
        return label;
    }

    public QueueType queue() {
        return queue;
    }

    public BuildingType building() {
        return queue.building();
    }

    /** Level of the queue building needed to recruit this unit. */
    public int requiredLevel() {
        return requiredLevel;
    }

    public Resources cost() {
        return cost;
    }

    public int population() {
        return population;
    }

    public int attack() {
        return attack;
    }

    public int defense() {
        return defense;
    }

    public int defenseCavalry() {
        return defenseCavalry;
    }

    public int carry() {
        return carry;
    }

    public int minutesPerField() {
        return minutesPerField;
    }

    public int baseSeconds() {
        return baseSeconds;
    }
}
