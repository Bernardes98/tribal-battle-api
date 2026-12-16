package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.MarketRules;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MarketRulesTest {

    @Test
    void merchantsGrowWithTheMarket() {
        assertThat(MarketRules.merchants(0)).isZero();
        assertThat(MarketRules.merchants(1)).isEqualTo(2);
        assertThat(MarketRules.merchants(5)).isEqualTo(3);
        assertThat(MarketRules.merchants(25)).isGreaterThan(MarketRules.merchants(24));
    }

    @Test
    void oneMerchantPerThousand() {
        assertThat(MarketRules.merchantsFor(1)).isEqualTo(1);
        assertThat(MarketRules.merchantsFor(1000)).isEqualTo(1);
        assertThat(MarketRules.merchantsFor(1001)).isEqualTo(2);
    }

    @Test
    void travelTimeScalesWithDistanceAndSpeed() {
        assertThat(MarketRules.travelMillis(10, 1)).isEqualTo(10 * 6 * 60_000L);
        assertThat(MarketRules.travelMillis(10, 2)).isEqualTo(5 * 6 * 60_000L);
        assertThat(MarketRules.travelMillis(0, 1)).isEqualTo(1000);
    }
}
