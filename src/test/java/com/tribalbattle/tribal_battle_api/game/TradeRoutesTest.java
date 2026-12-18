package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.TradeRoutes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TradeRoutesTest {

    @Test
    void sendsWhatIsAskedAboveTheReserve() {
        Resources cargo = TradeRoutes.shipment(new Resources(1000, 500, 0), new Resources(5000, 800, 900),
                new Resources(1000, 500, 0), 10);
        assertThat(cargo).isEqualTo(new Resources(1000, 300, 0));
    }

    @Test
    void nothingBelowTheReserveOrWithoutMerchants() {
        assertThat(TradeRoutes.shipment(new Resources(1000, 1000, 1000), new Resources(100, 100, 100),
                new Resources(200, 200, 200), 10)).isEqualTo(new Resources(0, 0, 0));
        assertThat(TradeRoutes.shipment(new Resources(1000, 0, 0), new Resources(5000, 0, 0),
                new Resources(0, 0, 0), 0)).isEqualTo(new Resources(0, 0, 0));
    }

    @Test
    void shrinksEvenlyToWhatTheMerchantsCarry() {
        Resources cargo = TradeRoutes.shipment(new Resources(3000, 1000, 0), new Resources(9000, 9000, 9000),
                new Resources(0, 0, 0), 2);
        assertThat(cargo.wood() + cargo.stone() + cargo.iron()).isLessThanOrEqualTo(2000);
        assertThat(cargo).isEqualTo(new Resources(1500, 500, 0));
    }
}
