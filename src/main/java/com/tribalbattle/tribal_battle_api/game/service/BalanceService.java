package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.BalanceDtos.Amounts;
import com.tribalbattle.tribal_battle_api.game.dto.BalanceDtos.BalanceResponse;
import com.tribalbattle.tribal_battle_api.game.dto.BalanceDtos.BalanceTrip;
import com.tribalbattle.tribal_battle_api.game.dto.BalanceDtos.BalanceVillage;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTransport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameMarketOfferRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTransportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.MarketRules;
import com.tribalbattle.tribal_battle_api.game.rules.ResourceBalancer;
import com.tribalbattle.tribal_battle_api.game.rules.ResourceBalancer.Node;
import com.tribalbattle.tribal_battle_api.game.rules.ResourceBalancer.Trip;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** "Equilibrar recursos": spreads a player's resources over their villages with one click. */
@Service
@RequiredArgsConstructor
public class BalanceService {

    private final GameAccess access;
    private final GameVillageRepository villageRepository;
    private final GameTransportRepository transportRepository;
    private final GameMarketOfferRepository offerRepository;

    private record State(GameWorld world, List<GameVillage> villages, List<Node> nodes, Map<UUID, VillageRefResponse> refs, Instant now) {
    }

    @Transactional(readOnly = true)
    public BalanceResponse preview(String authorizationHeader, UUID worldId) {
        State state = load(authorizationHeader, worldId);
        return response(state, ResourceBalancer.plan(state.nodes(), MarketRules.CARRY_PER_MERCHANT), false);
    }

    @Transactional
    public BalanceResponse send(String authorizationHeader, UUID worldId) {
        State state = load(authorizationHeader, worldId);
        GameAccess.requireOpen(state.world());
        List<Trip> trips = ResourceBalancer.plan(state.nodes(), MarketRules.CARRY_PER_MERCHANT);
        if (trips.isEmpty()) {
            throw GameException.conflict("BALANCE_NOTHING", "Suas aldeias já estão equilibradas (ou não há mercadores livres).");
        }
        Map<UUID, GameVillage> byId = new HashMap<>();
        state.villages().forEach(v -> byId.put(v.getId(), v));
        for (Trip trip : trips) {
            GameVillage from = byId.get(trip.from());
            GameVillage to = byId.get(trip.to());
            VillageEngine.pay(from, new Resources(trip.wood(), trip.stone(), trip.iron()));
            transportRepository.save(GameTransport.builder()
                    .worldId(from.getWorldId())
                    .originVillageId(from.getId())
                    .targetVillageId(to.getId())
                    .status(GameTransport.Status.OUTBOUND)
                    .wood(trip.wood())
                    .stone(trip.stone())
                    .iron(trip.iron())
                    .coins(0)
                    .merchants(trip.merchants())
                    .sentAt(state.now())
                    .arrivesAt(state.now().plusMillis(travel(from, to, state.world())))
                    .trade(false)
                    .build());
        }
        villageRepository.saveAll(byId.values());
        return response(state, trips, true);
    }

    private State load(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        access.catchUp();
        GamePlayer player = access.requirePlayer(user, worldId);
        GameWorld world = access.requireWorld(worldId);
        Instant now = access.now();
        List<GameVillage> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
        List<Node> nodes = new ArrayList<>();
        Map<UUID, VillageRefResponse> refs = new HashMap<>();
        for (GameVillage village : villages) {
            VillageEngine.synchronize(village, world.getSpeed(), now);
            long[] incoming = new long[3];
            for (GameTransport t : transportRepository.findByOriginVillageIdOrTargetVillageIdOrderByArrivesAtAsc(village.getId(), village.getId())) {
                if (t.getTargetVillageId().equals(village.getId()) && t.getStatus() == GameTransport.Status.OUTBOUND) {
                    incoming[0] += t.getWood();
                    incoming[1] += t.getStone();
                    incoming[2] += t.getIron();
                }
            }
            int level = village.level(BuildingType.MARKET);
            long busy = transportRepository.merchantsOut(village.getId()) + offerRepository.merchantsReserved(village.getId());
            int free = level <= 0 ? 0 : (int) Math.max(0, MarketRules.merchants(level) - busy);
            Resources stock = VillageEngine.stock(village);
            nodes.add(new Node(village.getId(), village.getX(), village.getY(),
                    new long[]{stock.wood(), stock.stone(), stock.iron()}, incoming, VillageEngine.storageCapacity(village), free));
            refs.put(village.getId(), new VillageRefResponse(village.getId(), village.getName(), village.getX(), village.getY(), player.getName()));
        }
        return new State(world, villages, nodes, refs, now);
    }

    private static long travel(GameVillage from, GameVillage to, GameWorld world) {
        double distance = CombatResolver.distance(from.getX(), from.getY(), to.getX(), to.getY());
        return MarketRules.travelMillis(distance, world.getUnitSpeed());
    }

    private static BalanceResponse response(State state, List<Trip> trips, boolean sent) {
        Map<UUID, long[]> delta = new HashMap<>();
        for (Trip trip : trips) {
            long[] out = delta.computeIfAbsent(trip.from(), k -> new long[3]);
            long[] in = delta.computeIfAbsent(trip.to(), k -> new long[3]);
            out[0] -= trip.wood();
            out[1] -= trip.stone();
            out[2] -= trip.iron();
            in[0] += trip.wood();
            in[1] += trip.stone();
            in[2] += trip.iron();
        }
        Map<UUID, GameVillage> byId = new HashMap<>();
        state.villages().forEach(v -> byId.put(v.getId(), v));
        List<BalanceVillage> villages = new ArrayList<>();
        for (Node node : state.nodes()) {
            long[] d = delta.getOrDefault(node.id(), new long[3]);
            long[] have = new long[3];
            for (int r = 0; r < 3; r++) have[r] = node.stock()[r] + node.incoming()[r];
            villages.add(new BalanceVillage(state.refs().get(node.id()), node.capacity(),
                    byId.get(node.id()).level(BuildingType.MARKET), node.freeMerchants(),
                    new Amounts(have[0], have[1], have[2]),
                    new Amounts(have[0] + d[0], have[1] + d[1], have[2] + d[2])));
        }
        List<BalanceTrip> tripResponses = trips.stream()
                .map(t -> new BalanceTrip(state.refs().get(t.from()), state.refs().get(t.to()), t.wood(), t.stone(), t.iron(), t.merchants(),
                        travel(byId.get(t.from()), byId.get(t.to()), state.world())))
                .toList();
        return new BalanceResponse(sent, MarketRules.CARRY_PER_MERCHANT, villages, tripResponses);
    }
}
