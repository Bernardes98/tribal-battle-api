package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.ArrayList;
import java.util.List;

/**
 * What a building does at a given level, in numbers a player can compare:
 * the value now and the value after the next upgrade.
 */
public final class BuildingEffects {

    /** One effect of a building. {@code next} is null when there is no next level. */
    public record Effect(String key, String label, double current, Double next, String unit) {
    }

    private BuildingEffects() {
    }

    /**
     * @param level      level the village has now
     * @param nextLevel  level the next upgrade reaches (after anything already queued)
     * @param worldSpeed world speed, which scales production
     */
    public static List<Effect> of(BuildingType building, int level, int nextLevel, double worldSpeed) {
        boolean hasNext = nextLevel <= building.maxLevel();
        List<Effect> effects = new ArrayList<>();
        switch (building) {
            case HALL -> effects.add(effect("BUILD_TIME", "Tempo de construção", hasNext,
                    buildTime(level), buildTime(nextLevel), "%"));
            case LUMBER_CAMP, QUARRY, IRON_MINE -> effects.add(effect("PRODUCTION", "Produção base", hasNext,
                    Math.round(GameFormulas.productionPerHour(level, worldSpeed)),
                    Math.round(GameFormulas.productionPerHour(nextLevel, worldSpeed)), "/h"));
            case WAREHOUSE -> effects.add(effect("STORAGE", "Capacidade por recurso", hasNext,
                    GameFormulas.storageCapacity(level), GameFormulas.storageCapacity(nextLevel), ""));
            case HOMESTEAD -> effects.add(effect("POPULATION", "População máxima", hasNext,
                    GameFormulas.populationCapacity(level), GameFormulas.populationCapacity(nextLevel), ""));
            case HIDEOUT -> effects.add(effect("HIDDEN", "Escondido por recurso", hasNext,
                    GameFormulas.hiddenCapacity(level), GameFormulas.hiddenCapacity(nextLevel), ""));
            case BARRACKS, STABLE, WORKSHOP -> effects.add(effect("RECRUIT_TIME", "Tempo de recrutamento", hasNext,
                    recruitTime(level), recruitTime(nextLevel), "%"));
            case PALISADE -> {
                effects.add(effect("WALL_BONUS", "Bônus de defesa", hasNext, 4.0 * level, 4.0 * nextLevel, "%"));
                effects.add(effect("WALL_FLAT", "Defesa básica", hasNext, 20.0 * level, 20.0 * nextLevel, ""));
            }
            case MARKET -> effects.add(effect("MERCHANTS", "Mercadores", hasNext,
                    MarketRules.merchants(level), MarketRules.merchants(nextLevel), ""));
            case HOSPITAL -> effects.add(effect("BEDS", "Leitos", hasNext,
                    GameFormulas.hospitalBeds(level), GameFormulas.hospitalBeds(nextLevel), ""));
            case WATCHTOWER -> effects.add(effect("RADIUS", "Raio de vigia", hasNext,
                    GameFormulas.watchtowerRadius(level), GameFormulas.watchtowerRadius(nextLevel), " campos"));
            default -> {
                // Forge, Shrine and Royal Court unlock things instead of scaling a number.
            }
        }
        return effects;
    }

    private static Effect effect(String key, String label, boolean hasNext, double current, double next, String unit) {
        return new Effect(key, label, current, hasNext ? next : null, unit);
    }

    /** Construction time as a share of the base time, in percent. */
    private static double buildTime(int hallLevel) {
        return Math.round(Math.pow(0.955, hallLevel) * 1000) / 10.0;
    }

    /** Recruitment time as a share of the level-1 time, in percent; 0 before the building exists. */
    private static double recruitTime(int level) {
        if (level <= 0) {
            return 0;
        }
        return Math.round(Math.pow(0.94, level - 1) * 1000) / 10.0;
    }
}
