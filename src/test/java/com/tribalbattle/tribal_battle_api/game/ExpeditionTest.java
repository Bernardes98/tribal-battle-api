package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.Expedition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ExpeditionTest {

    private static long total(Expedition.Offer offer) {
        return offer.reward().wood() + offer.reward().stone() + offer.reward().iron();
    }

    @Test
    void offersAreStableAndGrowWithLengthAndPoints() {
        UUID player = UUID.randomUUID();
        List<Expedition.Offer> first = Expedition.offers(player, 0, 100);
        assertThat(first).hasSize(3);
        assertThat(Expedition.offers(player, 0, 100)).isEqualTo(first);
        assertThat(first.get(0).length().duration()).isLessThan(first.get(1).length().duration());
        assertThat(first.get(1).length().duration()).isLessThan(first.get(2).length().duration());
        // Longer trips bring more, whatever the luck.
        assertThat(total(first.get(1))).isGreaterThan(total(first.get(0)));
        assertThat(total(first.get(2))).isGreaterThan(total(first.get(1)));
        // Within 90%..110% of the base for a new player; each of the three resources is rounded to 10.
        long base = Math.round(450 * Expedition.multiplier(100));
        assertThat(total(first.get(0))).isBetween(base * 90 / 100 - 15, base * 110 / 100 + 15);

        assertThat(Expedition.multiplier(0)).isEqualTo(1.0);
        assertThat(Expedition.multiplier(Expedition.POINTS_CAP)).isEqualTo(9.0);
        assertThat(Expedition.multiplier(10 * Expedition.POINTS_CAP)).isEqualTo(9.0);
        assertThat(total(Expedition.offers(player, 0, 10_000).get(2))).isGreaterThan(total(first.get(2)) * 3);

        // Rounds differ: over a few rounds the sites change.
        long distinct = java.util.stream.IntStream.range(0, 10)
                .mapToObj(round -> Expedition.offers(player, round, 100).get(0).site()).distinct().count();
        assertThat(distinct).isGreaterThan(1);
    }
}
