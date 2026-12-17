package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.BuildingEffects;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingEffects.Effect;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.MarketRules;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class BuildingEffectsTest {

    @Test
    void farmShowsPopulationNowAndAfterUpgrade() {
        Effect farm = BuildingEffects.of(BuildingType.HOMESTEAD, 3, 4, 1).get(0);
        assertThat(farm.key()).isEqualTo("POPULATION");
        assertThat(farm.current()).isEqualTo(GameFormulas.populationCapacity(3));
        assertThat(farm.next()).isEqualTo((double) GameFormulas.populationCapacity(4));
    }

    @Test
    void nextLevelFollowsTheQueue() {
        // Level 2 built, 3 already queued: the next upgrade reaches 4.
        Effect warehouse = BuildingEffects.of(BuildingType.WAREHOUSE, 2, 4, 1).get(0);
        assertThat(warehouse.current()).isEqualTo(GameFormulas.storageCapacity(2));
        assertThat(warehouse.next()).isEqualTo((double) GameFormulas.storageCapacity(4));
    }

    @Test
    void productionScalesWithWorldSpeed() {
        Effect slow = BuildingEffects.of(BuildingType.QUARRY, 5, 6, 1).get(0);
        Effect fast = BuildingEffects.of(BuildingType.QUARRY, 5, 6, 2).get(0);
        assertThat(fast.current()).isEqualTo(slow.current() * 2);
    }

    @Test
    void timesShrinkAsPercentages() {
        Effect hall = BuildingEffects.of(BuildingType.HALL, 1, 2, 1).get(0);
        assertThat(hall.unit()).isEqualTo("%");
        assertThat(hall.current()).isEqualTo(95.5);
        assertThat(hall.next()).isLessThan(hall.current());

        Effect barracksUnbuilt = BuildingEffects.of(BuildingType.BARRACKS, 0, 1, 1).get(0);
        assertThat(barracksUnbuilt.current()).isZero();
        assertThat(barracksUnbuilt.next()).isEqualTo(100.0);
    }

    @Test
    void palisadeAndMarket() {
        List<Effect> wall = BuildingEffects.of(BuildingType.PALISADE, 5, 6, 1);
        assertThat(wall).extracting(Effect::key).containsExactly("WALL_BONUS", "WALL_FLAT");
        assertThat(wall.get(0).current()).isEqualTo(20.0);
        assertThat(wall.get(1).next()).isEqualTo(120.0);
        assertThat(BuildingEffects.of(BuildingType.MARKET, 1, 2, 1).get(0).next()).isEqualTo((double) MarketRules.merchants(2));
    }

    @Test
    void maxLevelHasNoNextAndUnlockBuildingsHaveNoNumbers() {
        Effect hideout = BuildingEffects.of(BuildingType.HIDEOUT, 10, 11, 1).get(0);
        assertThat(hideout.next()).isNull();
        assertThat(BuildingEffects.of(BuildingType.FORGE, 3, 4, 1)).isEmpty();
        assertThat(BuildingEffects.of(BuildingType.COURT, 0, 1, 1)).isEmpty();
    }
}
