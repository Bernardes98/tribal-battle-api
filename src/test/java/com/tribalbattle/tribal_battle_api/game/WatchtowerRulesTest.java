package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class WatchtowerRulesTest {

    private static final Instant SENT = Instant.parse("2026-01-01T00:00:00Z");
    private static final Instant ARRIVES = SENT.plusSeconds(10_000);

    @Test
    void radiusGrowsOneFieldPerLevel() {
        assertThat(GameFormulas.watchtowerRadius(0)).isZero();
        assertThat(GameFormulas.watchtowerRadius(1)).isEqualTo(2);
        assertThat(GameFormulas.watchtowerRadius(20)).isEqualTo(21);
    }

    @Test
    void attacksAreSpottedWhenTheyEnterTheRadius() {
        assertThat(GameFormulas.spottedAt(SENT, ARRIVES, 10, 0)).isNull();
        // 10 fields away, radius 2: spotted for the last fifth of the trip.
        assertThat(GameFormulas.spottedAt(SENT, ARRIVES, 10, 2)).isEqualTo(SENT.plusSeconds(8_000));
        // Sent from inside the radius: spotted at once.
        assertThat(GameFormulas.spottedAt(SENT, ARRIVES, 1.5, 2)).isEqualTo(SENT);
    }

    @Test
    void theSlowestUnitSetsThePace() {
        assertThat(GameFormulas.slowestUnit(Map.of(UnitType.LANCER, 100, UnitType.RAM, 1))).isEqualTo(UnitType.RAM);
        assertThat(GameFormulas.slowestUnit(Map.of(UnitType.RIDER, 5, UnitType.SCOUT, 1))).isEqualTo(UnitType.RIDER);
        assertThat(GameFormulas.slowestUnit(Map.of(UnitType.EMISSARY, 1, UnitType.RAM, 4))).isEqualTo(UnitType.EMISSARY);
    }
}
