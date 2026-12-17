package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.DailyReward;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DailyRewardTest {

    // 2026-03-10 15:00 in Brasília (UTC-3)
    private static final Instant NOW = Instant.parse("2026-03-10T18:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 3, 10);

    @Test
    void daysFollowTheWorldClock() {
        // 01:00 UTC on the 11th is still the 10th in Brasília.
        assertThat(DailyReward.today(Instant.parse("2026-03-11T01:00:00Z"))).isEqualTo(TODAY);
        assertThat(DailyReward.nextReset(NOW)).isEqualTo(Instant.parse("2026-03-11T03:00:00Z"));
    }

    @Test
    void streakGrowsDayByDayAndWrapsAfterAWeek() {
        assertThat(DailyReward.nextDay(null, 0, NOW)).isEqualTo(1);
        assertThat(DailyReward.nextDay(TODAY.minusDays(1), 3, NOW)).isEqualTo(4);
        assertThat(DailyReward.nextDay(TODAY.minusDays(1), 7, NOW)).isEqualTo(1);
        // Already opened today: still today's chest.
        assertThat(DailyReward.nextDay(TODAY, 5, NOW)).isEqualTo(5);
    }

    @Test
    void missingADayStartsOver() {
        assertThat(DailyReward.nextDay(TODAY.minusDays(2), 6, NOW)).isEqualTo(1);
    }

    @Test
    void oneChestPerDay() {
        assertThat(DailyReward.available(null, NOW)).isTrue();
        assertThat(DailyReward.available(TODAY.minusDays(1), NOW)).isTrue();
        assertThat(DailyReward.available(TODAY, NOW)).isFalse();
    }

    @Test
    void theWeekGetsBetterAndEndsWithACoin() {
        assertThat(DailyReward.WEEK).hasSize(7);
        for (int i = 1; i < 7; i++) {
            assertThat(DailyReward.WEEK.get(i).resources().wood()).isGreaterThan(DailyReward.WEEK.get(i - 1).resources().wood());
        }
        assertThat(DailyReward.WEEK.get(6).coins()).isEqualTo(1);
    }
}
