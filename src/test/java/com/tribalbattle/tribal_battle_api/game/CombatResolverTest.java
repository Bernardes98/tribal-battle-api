package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CombatResolverTest {

    @Test
    void strongAttackWinsWithPartialLosses() {
        var outcome = CombatResolver.resolve(Map.of(UnitType.RAIDER, 100), Map.of(UnitType.LANCER, 10), 0, 0);
        assertThat(outcome.attackerWon()).isTrue();
        assertThat(outcome.defenderLossRatio()).isEqualTo(1.0);
        // defense = (10 + 10*15) = 160, attack = 4000 → (160/4000)^1.5
        assertThat(outcome.attackerLossRatio()).isCloseTo(Math.pow(160.0 / 4000, 1.5), within(1e-9));
    }

    @Test
    void weakAttackIsWipedOut() {
        var outcome = CombatResolver.resolve(Map.of(UnitType.RAIDER, 5), Map.of(UnitType.SWORDSMAN, 50), 3, 0);
        assertThat(outcome.attackerWon()).isFalse();
        assertThat(outcome.attackerLossRatio()).isEqualTo(1.0);
        assertThat(outcome.defenderLossRatio()).isBetween(0.0, 1.0);
    }

    @Test
    void cavalryFacesCavalryDefense() {
        var vsLancers = CombatResolver.resolve(Map.of(UnitType.RIDER, 10), Map.of(UnitType.LANCER, 30), 0, 0);
        var vsSwords = CombatResolver.resolve(Map.of(UnitType.RIDER, 10), Map.of(UnitType.SWORDSMAN, 30), 0, 0);
        assertThat(vsLancers.defensePower()).isGreaterThan(vsSwords.defensePower());
    }

    @Test
    void wallBoostsDefenseAndRamsLowerIt() {
        var noWall = CombatResolver.resolve(Map.of(UnitType.RAIDER, 50), Map.of(UnitType.LANCER, 20), 0, 0);
        var wall = CombatResolver.resolve(Map.of(UnitType.RAIDER, 50), Map.of(UnitType.LANCER, 20), 5, 0);
        assertThat(wall.defensePower()).isGreaterThan(noWall.defensePower());

        var rams = CombatResolver.resolve(Map.of(UnitType.RAIDER, 500, UnitType.RAM, 40), Map.of(UnitType.LANCER, 5), 5, 0);
        assertThat(rams.attackerWon()).isTrue();
        assertThat(rams.wallDuringBattle()).isLessThan(5);
        assertThat(rams.wallAfter()).isLessThan(5);
    }

    @Test
    void scoutsOnlyFightScouts() {
        var unseen = CombatResolver.resolve(Map.of(UnitType.SCOUT, 5), Map.of(UnitType.LANCER, 100), 0, 0);
        assertThat(unseen.battle()).isFalse();
        assertThat(unseen.scoutsSurvived()).isTrue();
        assertThat(unseen.scoutsLost()).isZero();

        var caught = CombatResolver.resolve(Map.of(UnitType.SCOUT, 5), Map.of(UnitType.SCOUT, 10), 0, 0);
        assertThat(caught.scoutsLost()).isEqualTo(5);
        assertThat(caught.scoutsSurvived()).isFalse();
    }

    @Test
    void forgeUpgradesBoostAttackAndDefense() {
        var plain = CombatResolver.resolve(Map.of(UnitType.RAIDER, 10), Map.of(UnitType.LANCER, 10), 0, 0);
        var sharp = CombatResolver.resolve(Map.of(UnitType.RAIDER, 10), Map.of(UnitType.LANCER, 10), 0, 0, 0.10, 0);
        var armored = CombatResolver.resolve(Map.of(UnitType.RAIDER, 10), Map.of(UnitType.LANCER, 10), 0, 0, 0, 0.25);
        assertThat(sharp.attackPower()).isCloseTo(plain.attackPower() * 1.10, org.assertj.core.data.Offset.offset(1e-9));
        // Village base defense (10) is not boosted, only troops (10 lancers x 15).
        assertThat(armored.defensePower()).isCloseTo(10 + 150 * 1.25, org.assertj.core.data.Offset.offset(1e-9));
    }

    @Test
    void heroItemsBoostTheirUnitAndRams() {
        var plain = CombatResolver.resolve(Map.of(UnitType.LANCER, 10, UnitType.RAIDER, 10), Map.of(), 0, 0);
        var spear = CombatResolver.resolve(Map.of(UnitType.LANCER, 10, UnitType.RAIDER, 10), Map.of(), 0, 0,
                new CombatResolver.Modifiers(0, 0, Map.of(UnitType.LANCER, 0.30), Map.of(), 1));
        // Only the lancers (10 x 10 attack) get +30%.
        assertThat(spear.attackPower() - plain.attackPower()).isCloseTo(30, org.assertj.core.data.Offset.offset(1e-9));

        var shield = CombatResolver.resolve(Map.of(UnitType.RAIDER, 10), Map.of(UnitType.LANCER, 10), 0, 0,
                new CombatResolver.Modifiers(0, 0, Map.of(), Map.of(UnitType.LANCER, 0.20), 1));
        assertThat(shield.defensePower()).isCloseTo(10 + 150 * 1.2, org.assertj.core.data.Offset.offset(1e-9));

        var rams = CombatResolver.resolve(Map.of(UnitType.RAIDER, 500, UnitType.RAM, 20), Map.of(), 10, 0);
        var hammer = CombatResolver.resolve(Map.of(UnitType.RAIDER, 500, UnitType.RAM, 20), Map.of(), 10, 0,
                new CombatResolver.Modifiers(0, 0, Map.of(), Map.of(), 2));
        assertThat(hammer.wallAfter()).isLessThan(rams.wallAfter());
    }

    @Test
    void luckChangesAttackPower() {
        var good = CombatResolver.resolve(Map.of(UnitType.RAIDER, 10), Map.of(), 0, 0.15);
        var bad = CombatResolver.resolve(Map.of(UnitType.RAIDER, 10), Map.of(), 0, -0.15);
        assertThat(good.attackPower()).isGreaterThan(bad.attackPower());
    }

    @Test
    void travelUsesSlowestUnit() {
        long fast = CombatResolver.travelMillis(Map.of(UnitType.SCOUT, 1), 10, 1);
        long slow = CombatResolver.travelMillis(Map.of(UnitType.SCOUT, 1, UnitType.RAM, 1), 10, 1);
        assertThat(fast).isEqualTo(10L * UnitType.SCOUT.minutesPerField() * 60_000);
        assertThat(slow).isEqualTo(10L * UnitType.RAM.minutesPerField() * 60_000);
    }
}
