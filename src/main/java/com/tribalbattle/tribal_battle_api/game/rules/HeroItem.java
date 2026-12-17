package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Items the hero finds by winning attacks. The hero carries one at a time and it only
 * works in battles the hero takes part in, attacking or defending.
 */
public enum HeroItem {

    //            label                    unit                 atk   def   siege
    ASH_SPEAR(   "Lança de Freixo",       UnitType.LANCER,     0.30, 0.20, 1.0),
    RUNE_SWORD(  "Espada Rúnica",         UnitType.SWORDSMAN,  0.20, 0.30, 1.0),
    RAIDER_AXE(  "Machado do Saqueador",  UnitType.RAIDER,     0.30, 0.10, 1.0),
    FALCON_BOW(  "Arco do Falcão",        UnitType.ARCHER,     0.20, 0.30, 1.0),
    WAR_BANNER(  "Estandarte de Guerra",  UnitType.RIDER,      0.30, 0.10, 1.0),
    WARDEN_HELM( "Elmo do Guardião",      UnitType.WARDEN,     0.20, 0.30, 1.0),
    SIEGE_HAMMER("Martelo de Cerco",      UnitType.RAM,        0.00, 0.00, 2.0),
    BRONZE_SIGHT("Mira de Bronze",        UnitType.TREBUCHET,  0.00, 0.00, 2.0);

    /** Chance of a new item after each won attack, once the first one was found. */
    public static final double FIND_CHANCE = 0.20;

    private final String label;
    private final UnitType unit;
    private final double attack;
    private final double defense;
    private final double siege;

    HeroItem(String label, UnitType unit, double attack, double defense, double siege) {
        this.label = label;
        this.unit = unit;
        this.attack = attack;
        this.defense = defense;
        this.siege = siege;
    }

    public String label() {
        return label;
    }

    /** Unit the item strengthens. */
    public UnitType unit() {
        return unit;
    }

    /** Extra attack of every unit of that type, e.g. 0.30 for +30%. */
    public double attack() {
        return attack;
    }

    /** Extra defense of every unit of that type. */
    public double defense() {
        return defense;
    }

    /** Multiplier on the wall or building damage of siege units. */
    public double siege() {
        return siege;
    }

    public String description() {
        if (siege > 1) {
            return unit == UnitType.RAM
                    ? "Aríetes derrubam o dobro da Paliçada."
                    : "Trabucos causam o dobro de dano aos edifícios.";
        }
        return unit.label() + ": +" + Math.round(attack * 100) + "% de ataque e +"
                + Math.round(defense * 100) + "% de defesa.";
    }
}
