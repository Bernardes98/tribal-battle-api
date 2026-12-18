package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.BattleSimulator;
import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.HeroItem;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BattleSimulatorTest {

    private static BattleSimulator.Setup setup(Map<UnitType, Integer> attackers, Map<UnitType, Integer> defenders, int wall,
                                               boolean night, HeroItem attackerItem) {
        return new BattleSimulator.Setup(attackers, defenders, wall, 0, 0, 1, night, attackerItem, null, 0, 0);
    }

    @Test
    void runsWorstNoAndBestLuck() {
        List<BattleSimulator.Result> results = BattleSimulator.run(setup(
                Map.of(UnitType.RAIDER, 100), Map.of(UnitType.SWORDSMAN, 50), 3, false, null));
        assertThat(results).extracting(BattleSimulator.Result::luck)
                .containsExactly(-CombatResolver.MAX_LUCK, 0.0, CombatResolver.MAX_LUCK);
        assertThat(results.get(0).attackPower()).isLessThan(results.get(1).attackPower());
        assertThat(results.get(1).attackPower()).isLessThan(results.get(2).attackPower());
        assertThat(results.get(0).defensePower()).isEqualTo(results.get(2).defensePower());
    }

    @Test
    void matchesTheRealCombatRules() {
        Map<UnitType, Integer> attackers = Map.of(UnitType.RAIDER, 300, UnitType.RAM, 20);
        Map<UnitType, Integer> defenders = Map.of(UnitType.LANCER, 100);
        BattleSimulator.Result result = BattleSimulator.run(setup(attackers, defenders, 5, false, null), "x", 0);
        CombatResolver.Outcome real = CombatResolver.resolve(attackers, defenders, 5, 0);
        assertThat(result.attackerWon()).isEqualTo(real.attackerWon()).isTrue();
        assertThat(result.attackPower()).isEqualTo(real.attackPower());
        assertThat(result.defensePower()).isEqualTo(real.defensePower());
        assertThat(result.wallAfter()).isEqualTo(real.wallAfter()).isLessThan(5);
        assertThat(result.defenderSurvivors()).isEmpty();
        assertThat(result.carry()).isPositive();
        assertThat(result.attackerSurvivors().get(UnitType.RAIDER) + result.attackerLost().getOrDefault(UnitType.RAIDER, 0))
                .isEqualTo(300);
    }

    @Test
    void tribeSkillsAddAttackAndDefense() {
        Map<UnitType, Integer> attackers = Map.of(UnitType.RAIDER, 100);
        Map<UnitType, Integer> defenders = Map.of(UnitType.LANCER, 60);
        BattleSimulator.Result plain = BattleSimulator.run(setup(attackers, defenders, 0, false, null), "x", 0);
        BattleSimulator.Result tribe = BattleSimulator.run(
                new BattleSimulator.Setup(attackers, defenders, 0, 0, 0, 1, false, null, null, 5, 5), "x", 0);
        assertThat(tribe.attackPower()).isCloseTo(plain.attackPower() * 1.10, org.assertj.core.data.Offset.offset(0.5));
        assertThat(tribe.defensePower()).isGreaterThan(plain.defensePower());
    }

    @Test
    void nightDoublesTheDefense() {
        Map<UnitType, Integer> attackers = Map.of(UnitType.RAIDER, 100);
        Map<UnitType, Integer> defenders = Map.of(UnitType.LANCER, 60);
        double day = BattleSimulator.run(setup(attackers, defenders, 0, false, null), "x", 0).defensePower();
        double night = BattleSimulator.run(setup(attackers, defenders, 0, true, null), "x", 0).defensePower();
        assertThat(night).isEqualTo(day * 2);
    }

    @Test
    void theHeroItemCountsOnlyWithTheHero() {
        Map<UnitType, Integer> withoutHero = Map.of(UnitType.RAIDER, 100);
        Map<UnitType, Integer> withHero = Map.of(UnitType.RAIDER, 100, UnitType.HERO, 1);
        Map<UnitType, Integer> defenders = Map.of(UnitType.LANCER, 10);
        double plain = BattleSimulator.run(setup(withoutHero, defenders, 0, false, HeroItem.RAIDER_AXE), "x", 0).attackPower();
        double noItem = BattleSimulator.run(setup(withoutHero, defenders, 0, false, null), "x", 0).attackPower();
        double hero = BattleSimulator.run(setup(withHero, defenders, 0, false, HeroItem.RAIDER_AXE), "x", 0).attackPower();
        double heroNoItem = BattleSimulator.run(setup(withHero, defenders, 0, false, null), "x", 0).attackPower();
        assertThat(plain).isEqualTo(noItem);
        assertThat(hero).isGreaterThan(heroNoItem);
    }

    @Test
    void scoutsOnlyMeansNoBattle() {
        BattleSimulator.Result result = BattleSimulator.run(setup(Map.of(UnitType.SCOUT, 5), Map.of(UnitType.SCOUT, 20), 0, false, null), "x", 0);
        assertThat(result.battle()).isFalse();
        assertThat(result.scoutsLost()).isEqualTo(5);
        assertThat(result.carry()).isZero();
    }
}
