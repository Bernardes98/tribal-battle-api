package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Medals a player earns once and keeps. Each one also unlocks a title the player can show next to
 * their name; the tier (bronze, silver, gold) says how hard it is.
 */
public enum Achievement {
    FIRST_RAID("Primeiro saque", "Traga recursos para casa de um ataque.", Tier.BRONZE, "Mão Leve", ProgressMetric.LOOT, null, 1),
    PLUNDERER("Mão leve", "Saqueie 50.000 recursos.", Tier.SILVER, "Bolso Cheio", ProgressMetric.LOOT, null, 50_000),
    MASTER_PLUNDERER("Rei do saque", "Saqueie 500.000 recursos.", Tier.GOLD, "Terror das Estradas", ProgressMetric.LOOT, null, 500_000),
    FIRST_BLOOD("Primeiro sangue", "Derrote tropas inimigas atacando.", Tier.BRONZE, "Primeiro Sangue", ProgressMetric.ATTACK, null, 1),
    WARLORD("Senhor da guerra", "Derrote 1.000 de população inimiga atacando.", Tier.GOLD, "Lâmina Rubra", ProgressMetric.ATTACK, null, 1_000),
    BULWARK("Muralha viva", "Derrote 500 de população atacante nas suas aldeias.", Tier.SILVER, "Muralha Viva", ProgressMetric.DEFENSE, null, 500),
    CONQUEROR("Conquistador", "Conquiste uma aldeia.", Tier.SILVER, "Estandarte Erguido", ProgressMetric.CONQUESTS, null, 1),
    EMPIRE("Império", "Governe 5 aldeias.", Tier.GOLD, "Coroa de Aldeias", ProgressMetric.VILLAGES, null, 5),
    MASTER_BUILDER("Mestre de obras", "Leve o Salão do Clã ao nível 20.", Tier.GOLD, "Mestre de Obras", ProgressMetric.BUILDING, BuildingType.HALL, 20),
    STONE_WALLS("Paredes de pedra", "Leve a Paliçada ao nível 12.", Tier.SILVER, "Pedra Firme", ProgressMetric.BUILDING, BuildingType.PALISADE, 12),
    TRIBESMAN("Laços de sangue", "Faça parte de uma tribo.", Tier.BRONZE, "Laço de Sangue", ProgressMetric.TRIBE, null, 1),
    APPRENTICE("Aprendiz", "Conclua todas as missões de início.", Tier.SILVER, "Aprendiz", ProgressMetric.QUESTS, null, Quest.values().length),
    GROWING("Aldeia crescida", "Some 1.000 pontos.", Tier.BRONZE, "Raiz Funda", ProgressMetric.POINTS, null, 1_000),
    PROSPEROUS("Terra próspera", "Some 10.000 pontos.", Tier.SILVER, "Celeiro Farto", ProgressMetric.POINTS, null, 10_000),
    SOVEREIGN("Soberania", "Some 50.000 pontos.", Tier.GOLD, "Trono de Pedra", ProgressMetric.POINTS, null, 50_000),
    VETERAN("Veterano de guerra", "Derrote 10.000 de população inimiga atacando.", Tier.GOLD, "Tempestade de Ferro", ProgressMetric.ATTACK, null, 10_000),
    UNBREAKABLE("Inquebrável", "Derrote 10.000 de população atacante nas suas aldeias.", Tier.GOLD, "Coração de Pedra", ProgressMetric.DEFENSE, null, 10_000),
    FAR_BANNERS("Bandeiras distantes", "Conquiste 10 aldeias.", Tier.GOLD, "Bandeira ao Longe", ProgressMetric.CONQUESTS, null, 10),
    FORTRESS("Fortaleza", "Leve a Paliçada ao nível 20.", Tier.GOLD, "Fortaleza Viva", ProgressMetric.BUILDING, BuildingType.PALISADE, 20);

    public enum Tier {
        BRONZE, SILVER, GOLD
    }

    private final String label;
    private final String description;
    private final Tier tier;
    private final String title;
    private final ProgressMetric metric;
    private final BuildingType building;
    private final long target;

    Achievement(String label, String description, Tier tier, String title, ProgressMetric metric, BuildingType building, long target) {
        this.label = label;
        this.description = description;
        this.tier = tier;
        this.title = title;
        this.metric = metric;
        this.building = building;
        this.target = target;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public Tier tier() {
        return tier;
    }

    /** The title this medal unlocks, shown after the player's name. */
    public String title() {
        return title;
    }

    public ProgressMetric metric() {
        return metric;
    }

    public BuildingType building() {
        return building;
    }

    public long target() {
        return target;
    }

    /** The achievement with this code, or null. */
    public static Achievement find(String code) {
        if (code == null) {
            return null;
        }
        try {
            return valueOf(code);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    /** The title text for a stored code, or null when there is none. */
    public static String titleOf(String code) {
        Achievement achievement = find(code);
        return achievement == null ? null : achievement.title();
    }
}
