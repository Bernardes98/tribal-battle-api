package com.tribalbattle.tribal_battle_api.game.rules;

/** Medals a player earns once and keeps. */
public enum Achievement {
    FIRST_RAID("Primeiro saque", "Traga recursos para casa de um ataque.", ProgressMetric.LOOT, null, 1),
    PLUNDERER("Mão leve", "Saqueie 50.000 recursos.", ProgressMetric.LOOT, null, 50_000),
    MASTER_PLUNDERER("Rei do saque", "Saqueie 500.000 recursos.", ProgressMetric.LOOT, null, 500_000),
    FIRST_BLOOD("Primeiro sangue", "Derrote tropas inimigas atacando.", ProgressMetric.ATTACK, null, 1),
    WARLORD("Senhor da guerra", "Derrote 1.000 de população inimiga atacando.", ProgressMetric.ATTACK, null, 1_000),
    BULWARK("Muralha viva", "Derrote 500 de população atacante nas suas aldeias.", ProgressMetric.DEFENSE, null, 500),
    CONQUEROR("Conquistador", "Conquiste uma aldeia.", ProgressMetric.CONQUESTS, null, 1),
    EMPIRE("Império", "Governe 5 aldeias.", ProgressMetric.VILLAGES, null, 5),
    MASTER_BUILDER("Mestre de obras", "Leve o Salão do Clã ao nível 20.", ProgressMetric.BUILDING, BuildingType.HALL, 20),
    STONE_WALLS("Paredes de pedra", "Leve a Paliçada ao nível 12.", ProgressMetric.BUILDING, BuildingType.PALISADE, 12),
    TRIBESMAN("Laços de sangue", "Faça parte de uma tribo.", ProgressMetric.TRIBE, null, 1),
    APPRENTICE("Aprendiz", "Conclua todas as missões de início.", ProgressMetric.QUESTS, null, Quest.values().length);

    private final String label;
    private final String description;
    private final ProgressMetric metric;
    private final BuildingType building;
    private final long target;

    Achievement(String label, String description, ProgressMetric metric, BuildingType building, long target) {
        this.label = label;
        this.description = description;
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

    public ProgressMetric metric() {
        return metric;
    }

    public BuildingType building() {
        return building;
    }

    public long target() {
        return target;
    }
}
