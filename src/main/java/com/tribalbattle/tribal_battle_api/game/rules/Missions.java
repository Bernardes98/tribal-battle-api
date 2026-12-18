package com.tribalbattle.tribal_battle_api.game.rules;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/**
 * Daily and weekly missions. Each day three of the five kinds are on offer, and each week another
 * three, in rotation; everyone in the world gets the same ones.
 */
public final class Missions {

    public static final int PER_PERIOD = 3;

    public enum Metric {
        BUILD, RECRUIT, WIN, LOOT, TRADE
    }

    public enum Period {
        DAY, WEEK;

        /** First day of the period containing {@code now}, in the world's calendar. */
        public LocalDate start(Instant now) {
            LocalDate today = DailyReward.today(now);
            return this == DAY ? today : today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        }

        public Instant end(LocalDate start) {
            return (this == DAY ? start.plusDays(1) : start.plusWeeks(1)).atStartOfDay(NightAndMorale.ZONE).toInstant();
        }
    }

    public record Mission(Period period, Metric metric, String title, long target, Resources reward) {
    }

    private static final List<Mission> DAILY = List.of(
            new Mission(Period.DAY, Metric.BUILD, "Construa 3 níveis de edifícios", 3, new Resources(250, 250, 250)),
            new Mission(Period.DAY, Metric.RECRUIT, "Recrute 40 tropas", 40, new Resources(300, 200, 300)),
            new Mission(Period.DAY, Metric.WIN, "Vença 2 ataques", 2, new Resources(300, 300, 200)),
            new Mission(Period.DAY, Metric.LOOT, "Saqueie 1.500 recursos", 1_500, new Resources(250, 300, 250)),
            new Mission(Period.DAY, Metric.TRADE, "Envie 1.000 recursos pelo Mercado", 1_000, new Resources(200, 300, 300)));

    private static final List<Mission> WEEKLY = List.of(
            new Mission(Period.WEEK, Metric.BUILD, "Construa 30 níveis de edifícios", 30, new Resources(2_500, 2_500, 2_500)),
            new Mission(Period.WEEK, Metric.RECRUIT, "Recrute 500 tropas", 500, new Resources(3_000, 2_000, 3_000)),
            new Mission(Period.WEEK, Metric.WIN, "Vença 20 ataques", 20, new Resources(3_000, 3_000, 2_000)),
            new Mission(Period.WEEK, Metric.LOOT, "Saqueie 25.000 recursos", 25_000, new Resources(2_500, 3_000, 2_500)),
            new Mission(Period.WEEK, Metric.TRADE, "Envie 15.000 recursos pelo Mercado", 15_000, new Resources(2_000, 3_000, 3_000)));

    private Missions() {
    }

    /** The missions on offer in the period that starts on {@code start}. */
    public static List<Mission> of(Period period, LocalDate start) {
        List<Mission> pool = period == Period.DAY ? DAILY : WEEKLY;
        long index = period == Period.DAY ? start.toEpochDay() : ChronoUnit.WEEKS.between(LocalDate.of(1970, 1, 5), start);
        int first = (int) Math.floorMod(index, (long) pool.size());
        List<Mission> chosen = new ArrayList<>();
        for (int i = 0; i < PER_PERIOD; i++) {
            chosen.add(pool.get((first + i) % pool.size()));
        }
        return chosen;
    }

    public static Mission find(Period period, LocalDate start, Metric metric) {
        return of(period, start).stream().filter(m -> m.metric() == metric).findFirst().orElse(null);
    }
}
