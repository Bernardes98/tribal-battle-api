package com.tribalbattle.tribal_battle_api.game;

import com.tribalbattle.tribal_battle_api.game.rules.ResourceBalancer;
import com.tribalbattle.tribal_battle_api.game.rules.ResourceBalancer.Node;
import com.tribalbattle.tribal_battle_api.game.rules.ResourceBalancer.Trip;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ResourceBalancerTest {

    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    private static Node node(UUID id, int x, long wood, long stone, long iron, long capacity, int merchants) {
        return new Node(id, x, 500, new long[]{wood, stone, iron}, new long[3], capacity, merchants);
    }

    @Test
    void richVillageFillsThePoorOne() {
        List<Trip> trips = ResourceBalancer.plan(List.of(
                node(A, 500, 8000, 8000, 2000, 10000, 20),
                node(B, 505, 0, 0, 2000, 10000, 20)), 1000);
        assertThat(trips).hasSize(1);
        Trip trip = trips.get(0);
        assertThat(trip.from()).isEqualTo(A);
        assertThat(trip.wood()).isEqualTo(4000);
        assertThat(trip.stone()).isEqualTo(4000);
        assertThat(trip.iron()).isZero();
        assertThat(trip.merchants()).isEqualTo(8);
    }

    @Test
    void sharesFollowWarehouseSizeAndCountIncoming() {
        // B has twice the warehouse, and 1000 wood already on its way.
        Node b = new Node(B, 505, 500, new long[]{0, 0, 0}, new long[]{1000, 0, 0}, 20000, 20);
        List<Trip> trips = ResourceBalancer.plan(List.of(node(A, 500, 8000, 0, 0, 10000, 20), b), 1000);
        // 9000 wood in total over 30000 capacity: A keeps 3000, B gets 6000 (1000 already coming).
        assertThat(trips).singleElement().satisfies(t -> assertThat(t.wood()).isEqualTo(5000));
    }

    @Test
    void merchantsLimitTheTripsAndNearestGetsFirst() {
        List<Trip> trips = ResourceBalancer.plan(List.of(
                node(A, 500, 9000, 0, 0, 10000, 2),
                node(B, 502, 0, 0, 0, 10000, 0),
                node(C, 540, 0, 0, 0, 10000, 0)), 1000);
        assertThat(trips).singleElement().satisfies(t -> {
            assertThat(t.to()).isEqualTo(B);
            assertThat(t.wood()).isEqualTo(2000);
            assertThat(t.merchants()).isEqualTo(2);
        });
    }

    @Test
    void nothingToDoWhenEvenOrWithoutMerchants() {
        assertThat(ResourceBalancer.plan(List.of(node(A, 500, 5000, 5000, 5000, 10000, 10), node(B, 505, 5100, 4900, 5000, 10000, 10)), 1000)).isEmpty();
        assertThat(ResourceBalancer.plan(List.of(node(A, 500, 9000, 0, 0, 10000, 0), node(B, 505, 0, 0, 0, 10000, 0)), 1000)).isEmpty();
        assertThat(ResourceBalancer.plan(List.of(node(A, 500, 9000, 0, 0, 10000, 5)), 1000)).isEmpty();
    }
}
