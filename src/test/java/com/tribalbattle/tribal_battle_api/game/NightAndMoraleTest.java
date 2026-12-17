package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class NightAndMoraleTest {

    @Test
    void nightRunsFromMidnightToEightInBrasilia() {
        // Brasília is UTC-3: 03:00Z is midnight there, 11:00Z is 8 o'clock.
        assertThat(NightAndMorale.isNight(Instant.parse("2026-06-10T02:59:59Z"))).isFalse();
        assertThat(NightAndMorale.isNight(Instant.parse("2026-06-10T03:00:00Z"))).isTrue();
        assertThat(NightAndMorale.isNight(Instant.parse("2026-06-10T10:59:59Z"))).isTrue();
        assertThat(NightAndMorale.isNight(Instant.parse("2026-06-10T11:00:00Z"))).isFalse();
        assertThat(NightAndMorale.nightFactor(Instant.parse("2026-06-10T05:00:00Z"), false)).isEqualTo(2.0);
        assertThat(NightAndMorale.nightFactor(Instant.parse("2026-06-10T05:00:00Z"), true)).isEqualTo(1.0);
    }

    @Test
    void nightWindowIsTheCurrentOrNextOne() {
        Instant afternoon = Instant.parse("2026-06-10T18:00:00Z");
        assertThat(NightAndMorale.nightStart(afternoon)).isEqualTo(Instant.parse("2026-06-11T03:00:00Z"));
        assertThat(NightAndMorale.nightEnd(afternoon)).isEqualTo(Instant.parse("2026-06-11T11:00:00Z"));
        Instant during = Instant.parse("2026-06-10T06:00:00Z");
        assertThat(NightAndMorale.nightStart(during)).isEqualTo(Instant.parse("2026-06-10T03:00:00Z"));
        assertThat(NightAndMorale.nightEnd(during)).isEqualTo(Instant.parse("2026-06-10T11:00:00Z"));
    }

    @Test
    void moraleProtectsMuchSmallerPlayersOnly() {
        assertThat(NightAndMorale.morale(1000, 1000, false)).isEqualTo(1.0);
        assertThat(NightAndMorale.morale(1000, 300, false)).isEqualTo(1.0);
        assertThat(NightAndMorale.morale(1000, 100, false)).isCloseTo(0.6, within(1e-9));
        assertThat(NightAndMorale.morale(100_000, 10, false)).isCloseTo(0.3003, within(1e-9));
        assertThat(NightAndMorale.morale(100_000, 10, true)).isEqualTo(1.0);
    }

    @Test
    void moraleWeakensTheAttackAndNightDoublesTheDefense() {
        Map<UnitType, Integer> attackers = Map.of(UnitType.RAIDER, 100);
        Map<UnitType, Integer> defenders = Map.of(UnitType.LANCER, 50);
        CombatResolver.Outcome plain = CombatResolver.resolve(attackers, defenders, 0, 0,
                new CombatResolver.Modifiers(0, 0, Map.of(), Map.of(), 1, 1, 1));
        CombatResolver.Outcome weak = CombatResolver.resolve(attackers, defenders, 0, 0,
                new CombatResolver.Modifiers(0, 0, Map.of(), Map.of(), 1, 0.5, 1));
        CombatResolver.Outcome night = CombatResolver.resolve(attackers, defenders, 0, 0,
                new CombatResolver.Modifiers(0, 0, Map.of(), Map.of(), 1, 1, 2));
        assertThat(weak.attackPower()).isCloseTo(plain.attackPower() / 2, within(1e-6));
        assertThat(night.defensePower()).isCloseTo(plain.defensePower() * 2, within(1e-6));
    }
}
