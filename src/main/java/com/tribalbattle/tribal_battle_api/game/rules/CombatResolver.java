package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.EnumMap;
import java.util.Map;

/**
 * Pure battle math. Callers apply the returned loss ratios to each troop group.
 *
 * <ol>
 *   <li>Scout phase: defending scouts intercept attacking scouts.</li>
 *   <li>Main phase: attack (split into infantry and cavalry) against the
 *       matching defense of every defender, boosted by the palisade.</li>
 *   <li>The loser is wiped out; the winner loses {@code (loser/winner)^1.5}.</li>
 * </ol>
 */
public final class CombatResolver {

    public static final double MAX_LUCK = 0.15;
    private static final double LOSS_EXPONENT = 1.5;
    private static final double BASE_VILLAGE_DEFENSE = 10;
    private static final double WALL_FLAT_DEFENSE = 20;
    private static final double WALL_BONUS_PER_LEVEL = 0.04;

    private CombatResolver() {
    }

    public record Outcome(
            boolean battle,
            boolean attackerWon,
            double attackPower,
            double defensePower,
            double attackerLossRatio,
            double defenderLossRatio,
            int scoutsLost,
            boolean scoutsSurvived,
            int wallDuringBattle,
            int wallAfter
    ) {
    }

    /**
     * @param attackers  units sent in the attack
     * @param defenders  every unit defending the village (home troops plus support)
     * @param wallLevel  palisade level before the battle
     * @param luck       random factor in [-MAX_LUCK, MAX_LUCK] applied to attack
     */
    public static Outcome resolve(
            Map<UnitType, Integer> attackers,
            Map<UnitType, Integer> defenders,
            int wallLevel,
            double luck
    ) {
        return resolve(attackers, defenders, wallLevel, luck, 0, 0);
    }

    /**
     * @param attackBonus  extra attack from forge upgrades, e.g. 0.10 for +10%
     * @param defenseBonus extra troop defense from forge upgrades of the defending village
     */
    public static Outcome resolve(
            Map<UnitType, Integer> attackers,
            Map<UnitType, Integer> defenders,
            int wallLevel,
            double luck,
            double attackBonus,
            double defenseBonus
    ) {
        return resolve(attackers, defenders, wallLevel, luck, new Modifiers(attackBonus, defenseBonus, Map.of(), Map.of(), 1));
    }

    /**
     * Everything that strengthens one side beyond its troops.
     *
     * @param attackBonus  forge upgrade of the attacking village, e.g. 0.10 for +10%
     * @param defenseBonus forge upgrade of the defending village
     * @param unitAttack   extra attack per unit type (hero items on the attacking side)
     * @param unitDefense  extra defense per unit type (hero items among the defenders)
     * @param ramFactor    multiplier on the strength of the rams
     * @param morale       multiplier on the attack, in [0.3, 1] (see {@link NightAndMorale})
     * @param nightFactor  multiplier on the whole defense, 2 at night on players' villages
     */
    public record Modifiers(
            double attackBonus,
            double defenseBonus,
            Map<UnitType, Double> unitAttack,
            Map<UnitType, Double> unitDefense,
            double ramFactor,
            double morale,
            double nightFactor
    ) {
        public static final Modifiers NONE = new Modifiers(0, 0, Map.of(), Map.of(), 1);

        public Modifiers(double attackBonus, double defenseBonus, Map<UnitType, Double> unitAttack,
                         Map<UnitType, Double> unitDefense, double ramFactor) {
            this(attackBonus, defenseBonus, unitAttack, unitDefense, ramFactor, 1, 1);
        }
    }

    public static Outcome resolve(
            Map<UnitType, Integer> attackers,
            Map<UnitType, Integer> defenders,
            int wallLevel,
            double luck,
            Modifiers modifiers
    ) {
        double attackBonus = modifiers.attackBonus();
        double defenseBonus = modifiers.defenseBonus();
        int attackingScouts = attackers.getOrDefault(UnitType.SCOUT, 0);
        int defendingScouts = defenders.getOrDefault(UnitType.SCOUT, 0);
        int scoutsLost = scoutLosses(attackingScouts, defendingScouts);
        boolean scoutsSurvived = attackingScouts - scoutsLost > 0;

        double infantryAttack = 0;
        double cavalryAttack = 0;
        for (Map.Entry<UnitType, Integer> entry : attackers.entrySet()) {
            if (entry.getKey() == UnitType.SCOUT) {
                continue;
            }
            double value = (double) entry.getKey().attack() * entry.getValue()
                    * (1 + modifiers.unitAttack().getOrDefault(entry.getKey(), 0.0));
            if (entry.getKey().queue() == QueueType.CAVALRY) {
                cavalryAttack += value;
            } else {
                infantryAttack += value;
            }
        }
        double totalAttack = infantryAttack + cavalryAttack;

        if (totalAttack <= 0) {
            // Pure scouting run: no fight besides the scout phase.
            return new Outcome(false, scoutsSurvived, 0, 0, 0, 0, scoutsLost, scoutsSurvived, wallLevel, wallLevel);
        }

        int rams = (int) Math.round(attackers.getOrDefault(UnitType.RAM, 0) * modifiers.ramFactor());
        int wallDuring = Math.max(0, wallLevel - rams / (2 * (4 + wallLevel)));

        double infantryShare = infantryAttack / totalAttack;
        double cavalryShare = cavalryAttack / totalAttack;
        double troopDefense = 0;
        for (Map.Entry<UnitType, Integer> entry : defenders.entrySet()) {
            UnitType unit = entry.getKey();
            troopDefense += entry.getValue() * (unit.defense() * infantryShare + unit.defenseCavalry() * cavalryShare)
                    * (1 + modifiers.unitDefense().getOrDefault(unit, 0.0));
        }
        troopDefense *= 1 + defenseBonus;
        double defensePower = (BASE_VILLAGE_DEFENSE + WALL_FLAT_DEFENSE * wallDuring + troopDefense)
                * (1 + WALL_BONUS_PER_LEVEL * wallDuring) * modifiers.nightFactor();
        double attackPower = totalAttack * (1 + attackBonus) * (1 + luck) * modifiers.morale();

        boolean attackerWon = attackPower > defensePower;
        double attackerLossRatio;
        double defenderLossRatio;
        if (attackerWon) {
            attackerLossRatio = Math.pow(defensePower / attackPower, LOSS_EXPONENT);
            defenderLossRatio = 1;
        } else {
            attackerLossRatio = 1;
            defenderLossRatio = Math.pow(attackPower / defensePower, LOSS_EXPONENT);
        }

        int wallAfter = wallLevel;
        if (attackerWon && rams > 0) {
            int survivingRams = rams - (int) Math.round(rams * attackerLossRatio);  // already scaled by the ram factor
            wallAfter = Math.max(0, wallLevel - survivingRams / (2 + wallLevel));
        }

        return new Outcome(
                true,
                attackerWon,
                attackPower,
                defensePower,
                attackerLossRatio,
                defenderLossRatio,
                scoutsLost,
                scoutsSurvived,
                wallDuring,
                wallAfter
        );
    }

    static int scoutLosses(int attacking, int defending) {
        if (attacking <= 0 || defending <= 0) {
            return 0;
        }
        if (defending >= 2 * attacking) {
            return attacking;
        }
        return (int) Math.round(attacking * Math.pow(defending / (2.0 * attacking), LOSS_EXPONENT));
    }

    /**
     * Units lost by a group. Scouts are handled by the scout phase only.
     */
    public static Map<UnitType, Integer> losses(Map<UnitType, Integer> group, double ratio, int scoutsLost) {
        Map<UnitType, Integer> lost = new EnumMap<>(UnitType.class);
        group.forEach((unit, amount) -> {
            int value = unit == UnitType.SCOUT
                    ? Math.min(amount, scoutsLost)
                    : (int) Math.min(amount, Math.round(amount * ratio));
            if (value > 0) {
                lost.put(unit, value);
            }
        });
        return lost;
    }

    /** Units lost by a defending group; scouts die like any other unit. */
    public static Map<UnitType, Integer> defenderLosses(Map<UnitType, Integer> group, double ratio) {
        Map<UnitType, Integer> lost = new EnumMap<>(UnitType.class);
        group.forEach((unit, amount) -> {
            int value = (int) Math.min(amount, Math.round(amount * ratio));
            if (value > 0) {
                lost.put(unit, value);
            }
        });
        return lost;
    }

    /** Building levels destroyed by surviving trebuchets. */
    public static int trebuchetDamage(int survivingTrebuchets, int buildingLevel) {
        if (survivingTrebuchets <= 0 || buildingLevel <= 0) {
            return 0;
        }
        return Math.min(buildingLevel, survivingTrebuchets / (3 + buildingLevel));
    }

    /** Travel time in milliseconds for a group moving at the speed of its slowest unit. */
    public static long travelMillis(Map<UnitType, Integer> units, double distance, double unitSpeed) {
        int slowest = units.entrySet().stream()
                .filter(entry -> entry.getValue() > 0)
                .mapToInt(entry -> entry.getKey().minutesPerField())
                .max()
                .orElseThrow();
        return Math.round(distance * slowest * 60_000 / unitSpeed);
    }

    public static double distance(int x1, int y1, int x2, int y2) {
        return Math.hypot(x1 - x2, y1 - y2);
    }
}
