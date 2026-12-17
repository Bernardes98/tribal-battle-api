package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.WorldEvent;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class WorldEventTest {

    private static final Instant ORIGIN = Instant.parse("2026-03-01T12:00:00Z");

    @Test
    void eventsTakeTurnsWithPausesInBetween() {
        assertThat(WorldEvent.activeAt(ORIGIN, ORIGIN.minusSeconds(1))).isNull();
        assertThat(WorldEvent.activeAt(ORIGIN, ORIGIN).kind()).isEqualTo(WorldEvent.LOOT_MOON);
        assertThat(WorldEvent.activeAt(ORIGIN, ORIGIN.plus(Duration.ofHours(23)))).isNotNull();
        assertThat(WorldEvent.activeAt(ORIGIN, ORIGIN.plus(Duration.ofHours(24)))).isNull();
        assertThat(WorldEvent.activeAt(ORIGIN, ORIGIN.plus(Duration.ofHours(49))).kind()).isEqualTo(WorldEvent.MASONS_FESTIVAL);
        assertThat(WorldEvent.activeAt(ORIGIN, ORIGIN.plus(Duration.ofHours(97))).kind()).isEqualTo(WorldEvent.WAR_DRUMS);
        assertThat(WorldEvent.activeAt(ORIGIN, ORIGIN.plus(Duration.ofHours(145))).kind()).isEqualTo(WorldEvent.LOOT_MOON);
    }

    @Test
    void nextEventAndFactors() {
        WorldEvent.Occurrence next = WorldEvent.nextAfter(ORIGIN, ORIGIN.plus(Duration.ofHours(30)));
        assertThat(next.kind()).isEqualTo(WorldEvent.MASONS_FESTIVAL);
        assertThat(next.startsAt()).isEqualTo(ORIGIN.plus(Duration.ofHours(48)));
        assertThat(next.endsAt()).isEqualTo(ORIGIN.plus(Duration.ofHours(72)));
        assertThat(WorldEvent.nextAfter(ORIGIN, ORIGIN.minusSeconds(5)).startsAt()).isEqualTo(ORIGIN);

        Instant festival = ORIGIN.plus(Duration.ofHours(50));
        assertThat(WorldEvent.factor(WorldEvent.MASONS_FESTIVAL, ORIGIN, festival)).isEqualTo(1.25);
        assertThat(WorldEvent.factor(WorldEvent.LOOT_MOON, ORIGIN, festival)).isEqualTo(1.0);
        assertThat(WorldEvent.factor(WorldEvent.LOOT_MOON, ORIGIN, ORIGIN.plusSeconds(60))).isEqualTo(1.5);
    }
}
