package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Tribe skills: bought with the tribe treasury, they help every village of every member.
 * Level n costs {@code baseCost * n}.
 */
public enum TribeSkill {
    HARVEST("Colheita farta", "Produção de madeira, pedra e ferro", 0.03, 20_000),
    DEFENSE("Escudos unidos", "Defesa das tropas nas aldeias", 0.02, 15_000),
    ATTACK("Fúria da tribo", "Ataque das tropas enviadas", 0.02, 15_000);

    public static final int MAX_LEVEL = 5;

    private final String label;
    private final String effect;
    private final double perLevel;
    private final long baseCost;

    TribeSkill(String label, String effect, double perLevel, long baseCost) {
        this.label = label;
        this.effect = effect;
        this.perLevel = perLevel;
        this.baseCost = baseCost;
    }

    public String label() {
        return label;
    }

    public String effect() {
        return effect;
    }

    public double perLevel() {
        return perLevel;
    }

    /** Extra multiplier at this level, e.g. 0.06 for +6%. */
    public double bonus(Integer level) {
        return level == null ? 0 : perLevel * Math.max(0, Math.min(MAX_LEVEL, level));
    }

    /** Price of reaching {@code level}. */
    public long cost(int level) {
        return baseCost * level;
    }
}
