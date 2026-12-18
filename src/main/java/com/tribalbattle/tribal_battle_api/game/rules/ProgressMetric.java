package com.tribalbattle.tribal_battle_api.game.rules;

/** Something about a player that quests and achievements can measure. */
public enum ProgressMetric {
    LOOT,
    ATTACK,
    DEFENSE,
    CONQUESTS,
    VILLAGES,
    TRIBE,
    QUESTS,
    /** Sum of the points of the player's villages. */
    POINTS,
    /** Highest level of {@code building} among the player's villages. */
    BUILDING,
    /** Units of {@code unit} at home across the player's villages. */
    UNITS
}
