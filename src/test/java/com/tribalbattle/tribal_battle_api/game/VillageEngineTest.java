package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.entity.BuildOrder;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.GameException;
import com.tribalbattle.tribal_battle_api.game.service.VillageEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class VillageEngineTest {

    private static final double SPEED = 1.0;
    private static final Instant T0 = Instant.parse("2026-01-01T00:00:00Z");

    private GameVillage village;

    @BeforeEach
    void setUp() {
        village = GameVillage.builder().name("Teste").x(500).y(500).build();
        VillageEngine.initialize(village, T0);
    }

    @Test
    void startsWithBaseBuildingsAndResources() {
        assertThat(village.level(BuildingType.HALL)).isEqualTo(1);
        assertThat(village.level(BuildingType.BARRACKS)).isZero();
        assertThat(village.getWood()).isEqualTo(500.0);
    }

    @Test
    void producesResourcesOverTimeUpToStorage() {
        VillageEngine.synchronize(village, SPEED, T0.plus(Duration.ofHours(1)));
        double hourly = GameFormulas.productionPerHour(1, SPEED);
        assertThat(village.getWood()).isCloseTo(500 + hourly, within(0.001));

        VillageEngine.synchronize(village, SPEED, T0.plus(Duration.ofDays(30)));
        assertThat(village.getWood()).isEqualTo((double) GameFormulas.storageCapacity(1));
    }

    @Test
    void constructionCompletesAndChangesProductionMidway() {
        BuildOrder order = VillageEngine.enqueueBuild(village, BuildingType.LUMBER_CAMP, SPEED, T0);
        order.setId(UUID.randomUUID());
        double afterPay = village.getWood();
        long seconds = Duration.between(order.getStartedAt(), order.getFinishesAt()).getSeconds();

        Instant later = order.getFinishesAt().plus(Duration.ofHours(1));
        VillageEngine.synchronize(village, SPEED, later);

        assertThat(village.level(BuildingType.LUMBER_CAMP)).isEqualTo(2);
        assertThat(village.getBuildOrders()).isEmpty();
        double expected = afterPay
                + GameFormulas.productionPerHour(1, SPEED) * seconds / 3600.0
                + GameFormulas.productionPerHour(2, SPEED);
        assertThat(village.getWood()).isCloseTo(expected, within(0.01));
    }

    @Test
    void queuedOrdersRunOneAfterAnother() {
        BuildOrder first = VillageEngine.enqueueBuild(village, BuildingType.HALL, SPEED, T0);
        BuildOrder second = VillageEngine.enqueueBuild(village, BuildingType.HALL, SPEED, T0);

        assertThat(second.getTargetLevel()).isEqualTo(3);
        assertThat(second.getStartedAt()).isEqualTo(first.getFinishesAt());
    }

    @Test
    void rejectsBuildingWithUnmetRequirements() {
        assertThatThrownBy(() -> VillageEngine.enqueueBuild(village, BuildingType.STABLE, SPEED, T0))
                .isInstanceOf(GameException.class)
                .hasFieldOrPropertyWithValue("code", "BUILD_REQUIREMENTS");
    }

    @Test
    void rejectsBuildWhenQueueIsFull() {
        village.setWood(5000.0);
        village.setStone(5000.0);
        village.setIron(5000.0);
        village.getBuildings().put(BuildingType.WAREHOUSE, 10);
        for (int i = 0; i < GameFormulas.MAX_BUILD_QUEUE; i++) {
            VillageEngine.enqueueBuild(village, BuildingType.LUMBER_CAMP, SPEED, T0);
        }
        assertThatThrownBy(() -> VillageEngine.enqueueBuild(village, BuildingType.QUARRY, SPEED, T0))
                .hasFieldOrPropertyWithValue("code", "BUILD_QUEUE_FULL");
    }

    @Test
    void cancelRefundsAndShiftsLaterOrders() {
        BuildOrder first = VillageEngine.enqueueBuild(village, BuildingType.HALL, SPEED, T0);
        first.setId(UUID.randomUUID());
        BuildOrder second = VillageEngine.enqueueBuild(village, BuildingType.QUARRY, SPEED, T0);
        second.setId(UUID.randomUUID());
        Duration secondDuration = Duration.between(second.getStartedAt(), second.getFinishesAt());
        double woodBeforeCancel = village.getWood();

        VillageEngine.cancelBuild(village, first.getId(), T0);

        assertThat(village.getWood()).isEqualTo(woodBeforeCancel + first.getCostWood());
        assertThat(second.getStartedAt()).isEqualTo(T0);
        assertThat(second.getFinishesAt()).isEqualTo(T0.plus(secondDuration));
    }

    @Test
    void recruitsUnitsGradually() {
        village.getBuildings().put(BuildingType.BARRACKS, 1);
        RecruitOrder order = VillageEngine.enqueueRecruit(village, UnitType.LANCER, 5, SPEED, T0);

        VillageEngine.synchronize(village, SPEED, T0.plusMillis(order.getUnitMillis() * 2 + 10));
        assertThat(village.unitCount(UnitType.LANCER)).isEqualTo(2);
        assertThat(order.getCompleted()).isEqualTo(2);

        VillageEngine.synchronize(village, SPEED, order.getFinishesAt());
        assertThat(village.unitCount(UnitType.LANCER)).isEqualTo(5);
        assertThat(village.getRecruitOrders()).isEmpty();
    }

    @Test
    void recruitmentNeedsBuildingAndPopulation() {
        assertThatThrownBy(() -> VillageEngine.enqueueRecruit(village, UnitType.LANCER, 1, SPEED, T0))
                .hasFieldOrPropertyWithValue("code", "RECRUIT_REQUIREMENTS");

        village.getBuildings().put(BuildingType.BARRACKS, 1);
        village.setWood(1e9);
        village.setStone(1e9);
        village.setIron(1e9);
        int free = VillageEngine.populationCapacity(village) - VillageEngine.populationUsed(village);
        assertThatThrownBy(() -> VillageEngine.enqueueRecruit(village, UnitType.LANCER, free + 1, SPEED, T0))
                .hasFieldOrPropertyWithValue("code", "RECRUIT_POPULATION");
        assertThat(VillageEngine.maxRecruitable(village, UnitType.LANCER)).isEqualTo(free);
    }

    @Test
    void cancellingRecruitRefundsRemainingUnits() {
        village.getBuildings().put(BuildingType.BARRACKS, 1);
        RecruitOrder order = VillageEngine.enqueueRecruit(village, UnitType.LANCER, 4, SPEED, T0);
        order.setId(UUID.randomUUID());
        double woodAfterPay = village.getWood();

        VillageEngine.cancelRecruit(village, order.getId(), T0);

        long refund = Math.round(UnitType.LANCER.cost().wood() * 4 * GameFormulas.CANCEL_REFUND_RATE);
        assertThat(village.getWood()).isEqualTo(woodAfterPay + refund);
        assertThat(village.getRecruitOrders()).isEmpty();
    }

    @Test
    void researchNeedsForgeAndUnlocksUnits() {
        village.getBuildings().put(BuildingType.BARRACKS, 2);
        village.setWood(1e5);
        village.setStone(1e5);
        village.setIron(1e5);
        assertThatThrownBy(() -> VillageEngine.enqueueRecruit(village, UnitType.SWORDSMAN, 1, SPEED, T0))
                .hasFieldOrPropertyWithValue("code", "RECRUIT_RESEARCH");
        assertThat(VillageEngine.researchBlocker(village, com.tribalbattle.tribal_battle_api.game.rules.Technology.UNIT_SWORDSMAN))
                .isEqualTo("BUILDING");

        village.getBuildings().put(BuildingType.FORGE, 1);
        var order = VillageEngine.enqueueResearch(village, com.tribalbattle.tribal_battle_api.game.rules.Technology.UNIT_SWORDSMAN, SPEED, T0);
        VillageEngine.synchronize(village, SPEED, order.getFinishesAt());
        assertThat(VillageEngine.isResearched(village, UnitType.SWORDSMAN)).isTrue();
        assertThat(village.getResearchOrders()).isEmpty();
        VillageEngine.enqueueRecruit(village, UnitType.SWORDSMAN, 1, SPEED, order.getFinishesAt());
    }

    @Test
    void harvestResearchCountsFromItsFinishingTime() {
        village.getBuildings().put(BuildingType.HALL, 3);
        village.getBuildings().put(BuildingType.WAREHOUSE, 30);
        village.setWood(1000.0);
        village.setStone(1000.0);
        village.setIron(1000.0);
        var order = VillageEngine.enqueueResearch(village, com.tribalbattle.tribal_battle_api.game.rules.Technology.HARVEST, SPEED, T0);
        double woodAfterPay = village.getWood();
        double base = VillageEngine.productionPerHour(village, BuildingType.LUMBER_CAMP, SPEED);
        java.time.Duration research = java.time.Duration.between(T0, order.getFinishesAt());

        VillageEngine.synchronize(village, SPEED, order.getFinishesAt().plus(research));
        double hours = research.toMillis() / 3_600_000.0;
        assertThat(village.getWood()).isCloseTo(woodAfterPay + base * hours + base * 1.1 * hours,
                org.assertj.core.data.Offset.offset(0.01));
    }

    @Test
    void healingHouseTakesInAFifthOfTheFallenUpToItsBedsAndHealsThem() {
        java.util.Map<UnitType, Integer> lost = new java.util.EnumMap<>(UnitType.class);
        lost.put(UnitType.LANCER, 104);
        lost.put(UnitType.HERO, 1);
        assertThat(VillageEngine.admitWounded(village, lost, T0, SPEED)).isEmpty();

        village.getBuildings().put(BuildingType.HOSPITAL, 1);
        int before = VillageEngine.populationUsed(village);
        assertThat(VillageEngine.admitWounded(village, lost, T0, SPEED)).containsExactly(java.util.Map.entry(UnitType.LANCER, 20));
        assertThat(VillageEngine.bedsUsed(village)).isEqualTo(20);
        assertThat(VillageEngine.populationUsed(village)).isEqualTo(before + 20);

        // 150 beds: only 130 more lancers fit.
        lost.put(UnitType.LANCER, 1000);
        assertThat(VillageEngine.admitWounded(village, lost, T0, SPEED)).containsExactly(java.util.Map.entry(UnitType.LANCER, 130));
        assertThat(VillageEngine.admitWounded(village, lost, T0, SPEED)).isEmpty();

        VillageEngine.synchronize(village, SPEED, T0.plus(GameFormulas.HEAL_TIME).minusSeconds(1));
        assertThat(village.unitCount(UnitType.LANCER)).isZero();
        VillageEngine.synchronize(village, SPEED, T0.plus(GameFormulas.HEAL_TIME));
        assertThat(village.unitCount(UnitType.LANCER)).isEqualTo(150);
        assertThat(village.getWounded()).isEmpty();
    }
}
