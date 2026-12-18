package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Runs the real combat rules ({@link CombatResolver}) on troops the player types in, three times:
 * with the worst luck, no luck and the best luck. Nothing is stored and nothing moves.
 */
public final class BattleSimulator {

    public static final int MAX_WALL = 20;
    public static final int MAX_RESEARCH = 5;

    private BattleSimulator() {
    }

    /** What the player sets up: both armies and everything that changes the fight. */
    public record Setup(
            Map<UnitType, Integer> attackers,
            Map<UnitType, Integer> defenders,
            int wall,
            int attackResearch,
            int defenseResearch,
            /** Attack multiplier from morale, 0.3 to 1. */
            double morale,
            boolean night,
            /** Item of the attacking hero; only counts when a hero attacks. */
            HeroItem attackerItem,
            /** Item of a defending hero; only counts when a hero defends. */
            HeroItem defenderItem,
            /** Tribe skill levels: Fúria da tribo for the attacker, Escudos unidos for the defender. */
            int attackTribe,
            int defenseTribe
    ) {
    }

    public record Result(
            String label,
            double luck,
            boolean battle,
            boolean attackerWon,
            double attackPower,
            double defensePower,
            Map<UnitType, Integer> attackerLost,
            Map<UnitType, Integer> defenderLost,
            Map<UnitType, Integer> attackerSurvivors,
            Map<UnitType, Integer> defenderSurvivors,
            int wallDuring,
            int wallAfter,
            /** How much the surviving attackers can carry home. */
            long carry,
            int scoutsLost
    ) {
    }

    public static List<Result> run(Setup setup) {
        return List.of(
                run(setup, "Com azar", -CombatResolver.MAX_LUCK),
                run(setup, "Sem sorte nem azar", 0),
                run(setup, "Com sorte", CombatResolver.MAX_LUCK));
    }

    public static Result run(Setup setup, String label, double luck) {
        Map<UnitType, Double> unitAttack = new EnumMap<>(UnitType.class);
        double ramFactor = 1;
        HeroItem attackItem = setup.attackers().getOrDefault(UnitType.HERO, 0) > 0 ? setup.attackerItem() : null;
        if (attackItem != null) {
            if (attackItem.attack() > 0) {
                unitAttack.put(attackItem.unit(), attackItem.attack());
            }
            if (attackItem.unit() == UnitType.RAM) {
                ramFactor = attackItem.siege();
            }
        }
        Map<UnitType, Double> unitDefense = new EnumMap<>(UnitType.class);
        HeroItem defenseItem = setup.defenders().getOrDefault(UnitType.HERO, 0) > 0 ? setup.defenderItem() : null;
        if (defenseItem != null && defenseItem.defense() > 0) {
            unitDefense.put(defenseItem.unit(), defenseItem.defense());
        }
        CombatResolver.Outcome outcome = CombatResolver.resolve(setup.attackers(), setup.defenders(), setup.wall(), luck,
                new CombatResolver.Modifiers(
                        Technology.ARMS_PER_LEVEL * setup.attackResearch() + TribeSkill.ATTACK.bonus(setup.attackTribe()),
                        Technology.ARMOR_PER_LEVEL * setup.defenseResearch() + TribeSkill.DEFENSE.bonus(setup.defenseTribe()),
                        unitAttack, unitDefense, ramFactor, setup.morale(),
                        setup.night() ? NightAndMorale.NIGHT_DEFENSE : 1));

        Map<UnitType, Integer> attackerLost = CombatResolver.losses(setup.attackers(), outcome.attackerLossRatio(), outcome.scoutsLost());
        Map<UnitType, Integer> defenderLost = outcome.battle()
                ? CombatResolver.defenderLosses(setup.defenders(), outcome.defenderLossRatio())
                : new EnumMap<>(UnitType.class);
        Map<UnitType, Integer> attackerSurvivors = subtract(setup.attackers(), attackerLost);
        long carry = 0;
        if (outcome.attackerWon() && outcome.battle()) {
            for (Map.Entry<UnitType, Integer> entry : attackerSurvivors.entrySet()) {
                carry += (long) entry.getKey().carry() * entry.getValue();
            }
        }
        return new Result(label, luck, outcome.battle(), outcome.attackerWon(), outcome.attackPower(), outcome.defensePower(),
                attackerLost, defenderLost, attackerSurvivors, subtract(setup.defenders(), defenderLost),
                outcome.wallDuringBattle(), outcome.wallAfter(), carry, outcome.scoutsLost());
    }

    private static Map<UnitType, Integer> subtract(Map<UnitType, Integer> group, Map<UnitType, Integer> lost) {
        Map<UnitType, Integer> left = new EnumMap<>(UnitType.class);
        group.forEach((unit, amount) -> {
            int value = amount - lost.getOrDefault(unit, 0);
            if (value > 0) {
                left.put(unit, value);
            }
        });
        return left;
    }
}
