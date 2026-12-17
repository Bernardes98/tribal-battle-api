package com.tribalbattle.tribal_battle_api.game.rules;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Daily reward: one chest a day, a little better each day in a row, up to day 7 (with a gold
 * coin). Days follow the world clock (Brasília); missing a day starts again at day 1, and after
 * day 7 the week starts over.
 */
public final class DailyReward {

    public record Day(int day, Resources resources, int coins) {
    }

    public static final List<Day> WEEK = List.of(
            new Day(1, new Resources(300, 300, 300), 0),
            new Day(2, new Resources(500, 500, 500), 0),
            new Day(3, new Resources(700, 700, 700), 0),
            new Day(4, new Resources(900, 900, 900), 0),
            new Day(5, new Resources(1200, 1200, 1200), 0),
            new Day(6, new Resources(1500, 1500, 1500), 0),
            new Day(7, new Resources(2000, 2000, 2000), 1)
    );

    private DailyReward() {
    }

    /** The world's calendar day at an instant. */
    public static LocalDate today(Instant now) {
        return now.atZone(NightAndMorale.ZONE).toLocalDate();
    }

    /** Start of the next world day, when a new chest can be opened. */
    public static Instant nextReset(Instant now) {
        return today(now).plusDays(1).atStartOfDay(NightAndMorale.ZONE).toInstant();
    }

    /** Whether today's chest is still closed. */
    public static boolean available(LocalDate lastClaimed, Instant now) {
        return lastClaimed == null || lastClaimed.isBefore(today(now));
    }

    /**
     * Day of the week the next chest is (1..7): the streak goes on if the last chest was
     * yesterday, otherwise it starts again.
     */
    public static int nextDay(LocalDate lastClaimed, int streak, Instant now) {
        LocalDate today = today(now);
        if (lastClaimed != null && lastClaimed.equals(today)) {
            return streak;
        }
        if (lastClaimed != null && lastClaimed.equals(today.minusDays(1))) {
            return streak >= WEEK.size() ? 1 : streak + 1;
        }
        return 1;
    }
}
