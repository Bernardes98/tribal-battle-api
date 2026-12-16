package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Immutable bundle of the three raw resources.
 */
public record Resources(
        long wood,
        long stone,
        long iron
) {

    public static final Resources ZERO = new Resources(0, 0, 0);

    public Resources plus(Resources other) {
        return new Resources(
                wood + other.wood,
                stone + other.stone,
                iron + other.iron
        );
    }

    public Resources times(long factor) {
        return new Resources(
                wood * factor,
                stone * factor,
                iron * factor
        );
    }

    public long total() {
        return wood + stone + iron;
    }
}
