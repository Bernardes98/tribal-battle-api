package com.tribalbattle.tribal_battle_api.game.rules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Plans merchant trips between a player's own villages so every warehouse ends up about equally
 * full (the same share of its capacity) for each resource. Resources already on their way count as
 * delivered. Small trips are skipped, and nobody sends more than its free merchants can carry.
 */
public final class ResourceBalancer {

    /** Trips carrying less than this are not worth a merchant. */
    public static final long MIN_TRIP = 300;

    private ResourceBalancer() {
    }

    /** One village: stock and incoming are wood, stone, iron. */
    public record Node(UUID id, int x, int y, long[] stock, long[] incoming, long capacity, int freeMerchants) {
    }

    public record Trip(UUID from, UUID to, long wood, long stone, long iron, int merchants) {
        public long total() {
            return wood + stone + iron;
        }
    }

    public static List<Trip> plan(List<Node> nodes, int carryPerMerchant) {
        int n = nodes.size();
        List<Trip> trips = new ArrayList<>();
        if (n < 2) return trips;
        long[][] surplus = new long[n][3];
        long[][] deficit = new long[n][3];
        long totalCapacity = nodes.stream().mapToLong(Node::capacity).sum();
        if (totalCapacity <= 0) return trips;
        for (int r = 0; r < 3; r++) {
            long total = 0;
            for (Node node : nodes) total += node.stock()[r] + node.incoming()[r];
            double fill = Math.min(1.0, total / (double) totalCapacity);
            for (int i = 0; i < n; i++) {
                Node node = nodes.get(i);
                long target = (long) Math.floor(fill * node.capacity());
                long have = node.stock()[r] + node.incoming()[r];
                if (have > target) {
                    // Only what is in the warehouse can leave.
                    surplus[i][r] = Math.min(have - target, node.stock()[r]);
                } else {
                    deficit[i][r] = target - have;
                }
            }
        }

        // Biggest givers first; each sends to its nearest takers first.
        List<Integer> senders = new ArrayList<>();
        for (int i = 0; i < n; i++) senders.add(i);
        senders.sort(Comparator.comparingLong((Integer i) -> -(surplus[i][0] + surplus[i][1] + surplus[i][2])).thenComparing(i -> nodes.get(i).id()));
        for (int s : senders) {
            Node from = nodes.get(s);
            long room = (long) from.freeMerchants() * carryPerMerchant;
            List<Integer> takers = new ArrayList<>();
            for (int j = 0; j < n; j++) if (j != s) takers.add(j);
            takers.sort(Comparator.comparingDouble((Integer j) -> CombatResolver.distance(from.x(), from.y(), nodes.get(j).x(), nodes.get(j).y()))
                    .thenComparing(j -> nodes.get(j).id()));
            for (int t : takers) {
                if (room < MIN_TRIP) break;
                long[] cargo = new long[3];
                long sum = 0;
                for (int r = 0; r < 3; r++) {
                    cargo[r] = Math.min(surplus[s][r], deficit[t][r]);
                    sum += cargo[r];
                }
                if (sum < MIN_TRIP) continue;
                if (sum > room) {
                    double scale = room / (double) sum;
                    sum = 0;
                    for (int r = 0; r < 3; r++) {
                        cargo[r] = (long) Math.floor(cargo[r] * scale);
                        sum += cargo[r];
                    }
                    if (sum < MIN_TRIP) continue;
                }
                int merchants = (int) Math.ceil(sum / (double) carryPerMerchant);
                room -= (long) merchants * carryPerMerchant;
                for (int r = 0; r < 3; r++) {
                    surplus[s][r] -= cargo[r];
                    deficit[t][r] -= cargo[r];
                }
                trips.add(new Trip(from.id(), nodes.get(t).id(), cargo[0], cargo[1], cargo[2], merchants));
            }
        }
        return trips;
    }
}
