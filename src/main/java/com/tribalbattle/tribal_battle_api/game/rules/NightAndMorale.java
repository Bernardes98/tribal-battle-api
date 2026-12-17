package com.tribalbattle.tribal_battle_api.game.rules;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Two simple rules that protect defenders.
 *
 * <ul>
 *   <li><b>Night:</b> from 0h to 8h (Brasília time) the troops of a player's village defend with
 *       double strength. Barbarian villages get no night bonus. What counts is the arrival time.</li>
 *   <li><b>Morale:</b> attacking a much smaller player weakens the attack:
 *       {@code morale = min(100%, 30% + 3 × defender points / attacker points)}.
 *       Morale is 100% against barbarians and while the defender has at least about a quarter
 *       of the attacker's points.</li>
 * </ul>
 */
public final class NightAndMorale {

    public static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    public static final int NIGHT_START_HOUR = 0;
    public static final int NIGHT_END_HOUR = 8;
    public static final double NIGHT_DEFENSE = 2.0;
    public static final double MIN_MORALE = 0.3;
    private static final double MORALE_SLOPE = 3;

    private NightAndMorale() {
    }

    public static boolean isNight(Instant at) {
        int hour = at.atZone(ZONE).getHour();
        return hour >= NIGHT_START_HOUR && hour < NIGHT_END_HOUR;
    }

    /** Defense multiplier for an attack arriving at {@code at} on a village of a player or a barbarian. */
    public static double nightFactor(Instant at, boolean barbarianTarget) {
        return !barbarianTarget && isNight(at) ? NIGHT_DEFENSE : 1;
    }

    /** Start of the night that is running at {@code at}, or of the next one. */
    public static Instant nightStart(Instant at) {
        ZonedDateTime local = at.atZone(ZONE);
        LocalDate day = local.toLocalDate();
        ZonedDateTime start = day.atTime(NIGHT_START_HOUR, 0).atZone(ZONE);
        ZonedDateTime end = day.atTime(NIGHT_END_HOUR, 0).atZone(ZONE);
        if (!local.isBefore(end)) {
            start = day.plusDays(1).atTime(NIGHT_START_HOUR, 0).atZone(ZONE);
        }
        return start.toInstant();
    }

    /** End of the night that is running at {@code at}, or of the next one. */
    public static Instant nightEnd(Instant at) {
        return nightStart(at).atZone(ZONE).toLocalDate().atTime(NIGHT_END_HOUR, 0).atZone(ZONE).toInstant();
    }

    /** Attack multiplier, in [0.3, 1]. */
    public static double morale(long attackerPoints, long defenderPoints, boolean barbarianTarget) {
        if (barbarianTarget || attackerPoints <= 0) {
            return 1;
        }
        double value = MIN_MORALE + MORALE_SLOPE * defenderPoints / (double) attackerPoints;
        return Math.max(MIN_MORALE, Math.min(1, value));
    }
}
