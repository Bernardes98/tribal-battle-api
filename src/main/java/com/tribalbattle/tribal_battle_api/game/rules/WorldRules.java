package com.tribalbattle.tribal_battle_api.game.rules;

import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import java.time.Instant;

/**
 * The rules that change from one world to another: night bonus, morale and world events.
 * Every place that applies them asks here, so a world with a rule turned off never feels it.
 */
public final class WorldRules {

    private WorldRules() {
    }

    /** The night defense factor of an attack landing at {@code at}; 1 when the world has no night. */
    public static double nightFactor(GameWorld world, Instant at, boolean barbarianTarget) {
        return world.nightOn() ? NightAndMorale.nightFactor(at, barbarianTarget) : 1;
    }

    /** The attacker's morale; 1 when the world has no morale. */
    public static double morale(GameWorld world, long attackerPoints, long defenderPoints, boolean barbarianTarget) {
        return world.moraleOn() ? NightAndMorale.morale(attackerPoints, defenderPoints, barbarianTarget) : 1;
    }

    /** The boost of a world event at {@code at}; 1 when the world has no events. */
    public static double eventFactor(GameWorld world, WorldEvent event, Instant at) {
        return world.eventsOn() ? WorldEvent.factor(event, world.getCreatedAt(), at) : 1;
    }
}
