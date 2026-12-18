package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.List;

/**
 * Prizes for the podium of each weekly feat ranking (attacker, defender, looter, conqueror).
 * They are handed out once the week is over (weeks run Monday to Sunday, UTC).
 */
public final class WeeklyAwards {

    public static final List<String> CATEGORIES = List.of("ATTACK", "DEFENSE", "LOOT", "CONQUESTS");

    /** Places that win a prize. */
    public static final int PODIUM = 3;

    private WeeklyAwards() {
    }

    /** Resources of each kind for a place, 1 to 3. */
    public static long prize(int place) {
        return switch (place) {
            case 1 -> 4_000;
            case 2 -> 2_500;
            case 3 -> 1_500;
            default -> 0;
        };
    }
}
