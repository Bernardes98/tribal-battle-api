package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingEffects;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.Technology;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * The game's rules as reference tables: every building level, every research level, every unit
 * and the combat numbers. Times are for world speed 1 with the Clan Hall at level 1; each
 * world divides them by its own speed.
 */
@Service
public class EncyclopediaService {

    public record EffectValue(String label, double value, String unit) {
    }

    public record BuildingLevel(int level, ResourceAmounts cost, long seconds, int population, int points,
                                List<EffectValue> effects) {
    }

    public record BuildingEntry(String type, String label, int maxLevel, int startLevel,
                                Map<String, Integer> requirements, List<BuildingLevel> levels) {
    }

    public record ResearchLevel(int level, ResourceAmounts cost, long seconds, int buildingLevel) {
    }

    public record ResearchEntry(String key, String label, String category, String building, String unit,
                                String prerequisite, String description, List<ResearchLevel> levels) {
    }

    public record UnitEntry(String type, String label, String queue, String building, int requiredLevel,
                            String research, ResourceAmounts cost, int population, int attack, int defense,
                            int defenseCavalry, int carry, int minutesPerField, int baseSeconds) {
    }

    public record CombatRules(double maxLuck, double baseVillageDefense, double wallFlatDefensePerLevel,
                              double wallBonusPerLevel, double nightDefense, int nightStartHour, int nightEndHour,
                              String nightZone, double minMorale, double woundedShare, double maxLoyalty,
                              int emissaryMinDrop, int emissaryMaxDrop, double emissaryMaxDistance,
                              double loyaltyRegenPerHour, double loyaltyAfterConquest) {
    }

    public record EncyclopediaResponse(List<BuildingEntry> buildings, List<UnitEntry> units,
                                       List<ResearchEntry> research, CombatRules combat) {
    }

    private final EncyclopediaResponse cached = build();

    public EncyclopediaResponse encyclopedia() {
        return cached;
    }

    private static EncyclopediaResponse build() {
        List<BuildingEntry> buildings = Arrays.stream(BuildingType.values()).map(building -> {
            List<BuildingLevel> levels = IntStream.rangeClosed(1, building.maxLevel()).mapToObj(level -> {
                List<EffectValue> effects = new ArrayList<>();
                for (BuildingEffects.Effect effect : BuildingEffects.of(building, level, level + 1, 1)) {
                    effects.add(new EffectValue(effect.label(), effect.current(), effect.unit()));
                }
                return new BuildingLevel(level, amounts(building.costFor(level)),
                        GameFormulas.buildSeconds(building, level, 1, 1),
                        building.populationAt(level), building.pointsAt(level), effects);
            }).toList();
            Map<String, Integer> requirements = new LinkedHashMap<>();
            building.requirements().forEach((type, level) -> requirements.put(type.name(), level));
            return new BuildingEntry(building.name(), building.label(), building.maxLevel(), building.startLevel(),
                    requirements, levels);
        }).toList();

        List<UnitEntry> units = Arrays.stream(UnitType.values()).map(unit -> {
            Technology research = Technology.forUnit(unit);
            return new UnitEntry(unit.name(), unit.label(), unit.queue().name(), unit.building().name(),
                    unit.requiredLevel(), research == null ? null : research.name(), amounts(unit.cost()),
                    unit.population(), unit.attack(), unit.defense(), unit.defenseCavalry(), unit.carry(),
                    unit.minutesPerField(), unit.baseSeconds());
        }).toList();

        List<ResearchEntry> research = Arrays.stream(Technology.values()).map(tech -> new ResearchEntry(
                tech.name(), tech.label(), tech.category().name(), tech.building().name(),
                tech.unit() == null ? null : tech.unit().name(),
                tech.prerequisite() == null ? null : tech.prerequisite().name(),
                tech.description(),
                IntStream.rangeClosed(1, tech.maxLevel()).mapToObj(level -> new ResearchLevel(level,
                        amounts(tech.costFor(level)), tech.secondsFor(level, 1),
                        tech.requiredBuildingLevel(level))).toList()
        )).toList();

        CombatRules combat = new CombatRules(
                CombatResolver.MAX_LUCK,
                CombatResolver.BASE_VILLAGE_DEFENSE,
                CombatResolver.WALL_FLAT_DEFENSE,
                CombatResolver.WALL_BONUS_PER_LEVEL,
                NightAndMorale.NIGHT_DEFENSE,
                NightAndMorale.NIGHT_START_HOUR,
                NightAndMorale.NIGHT_END_HOUR,
                NightAndMorale.ZONE.getId(),
                NightAndMorale.MIN_MORALE,
                GameFormulas.WOUNDED_SHARE,
                GameFormulas.MAX_LOYALTY,
                GameFormulas.EMISSARY_MIN_DROP,
                GameFormulas.EMISSARY_MAX_DROP,
                GameFormulas.EMISSARY_MAX_DISTANCE,
                GameFormulas.LOYALTY_REGEN_PER_HOUR,
                GameFormulas.LOYALTY_AFTER_CONQUEST);
        return new EncyclopediaResponse(buildings, units, research, combat);
    }

    private static ResourceAmounts amounts(Resources resources) {
        return new ResourceAmounts(resources.wood(), resources.stone(), resources.iron());
    }
}
