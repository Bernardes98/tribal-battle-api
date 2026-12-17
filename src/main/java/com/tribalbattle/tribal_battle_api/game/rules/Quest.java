package com.tribalbattle.tribal_battle_api.game.rules;

/** Guided starter tasks, in the order they are suggested, each with a resource reward. */
public enum Quest {
    LUMBER("Mais madeira", "Evolua a Serraria ao nível 3.", ProgressMetric.BUILDING, BuildingType.LUMBER_CAMP, null, 3, new Resources(150, 100, 50)),
    QUARRY("Barro para os muros", "Evolua o Poço de Argila ao nível 3.", ProgressMetric.BUILDING, BuildingType.QUARRY, null, 3, new Resources(100, 150, 50)),
    IRON("Ferro para as armas", "Evolua a Mina de Ferro ao nível 3.", ProgressMetric.BUILDING, BuildingType.IRON_MINE, null, 3, new Resources(100, 100, 150)),
    WAREHOUSE("Guardar o tesouro", "Evolua o Armazém ao nível 4.", ProgressMetric.BUILDING, BuildingType.WAREHOUSE, null, 4, new Resources(200, 200, 200)),
    BARRACKS("Campo de treino", "Construa o Quartel.", ProgressMetric.BUILDING, BuildingType.BARRACKS, null, 1, new Resources(200, 150, 100)),
    LANCERS("Primeiros soldados", "Tenha 10 Lanceiros na aldeia.", ProgressMetric.UNITS, null, UnitType.LANCER, 10, new Resources(250, 200, 150)),
    PALISADE("Cerque a aldeia", "Construa a Paliçada.", ProgressMetric.BUILDING, BuildingType.PALISADE, null, 1, new Resources(200, 250, 100)),
    RAID("Primeiro saque", "Ataque uma aldeia bárbara e traga recursos para casa.", ProgressMetric.LOOT, null, null, 1, new Resources(300, 300, 300)),
    HALL("Centro de comando", "Evolua o Salão do Clã ao nível 5.", ProgressMetric.BUILDING, BuildingType.HALL, null, 5, new Resources(400, 400, 300)),
    HERO("Um campeão para o clã", "Construa o Santuário e convoque o Herói.", ProgressMetric.UNITS, null, UnitType.HERO, 1, new Resources(400, 400, 400)),
    FORGE("Fogo na forja", "Construa a Forja para pesquisar novas tropas.", ProgressMetric.BUILDING, BuildingType.FORGE, null, 1, new Resources(300, 250, 350)),
    MARKET("Aberto para negócios", "Construa o Mercado.", ProgressMetric.BUILDING, BuildingType.MARKET, null, 1, new Resources(300, 300, 300)),
    TRIBE("Junte-se a uma tribo", "Funde uma tribo ou aceite um convite.", ProgressMetric.TRIBE, null, null, 1, new Resources(500, 500, 500));

    private final String label;
    private final String description;
    private final ProgressMetric metric;
    private final BuildingType building;
    private final UnitType unit;
    private final long target;
    private final Resources reward;

    Quest(String label, String description, ProgressMetric metric, BuildingType building, UnitType unit, long target, Resources reward) {
        this.label = label;
        this.description = description;
        this.metric = metric;
        this.building = building;
        this.unit = unit;
        this.target = target;
        this.reward = reward;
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

    public UnitType unit() {
        return unit;
    }

    public long target() {
        return target;
    }

    public Resources reward() {
        return reward;
    }
}
