package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameTradeRoute;
import com.tribalbattle.tribal_battle_api.game.entity.GameTransport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameMarketOfferRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTradeRouteRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTransportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.MarketRules;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.TradeRoutes;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Sends the merchants of trade routes that are due, one route per transaction. */
@Slf4j
@Service
public class TradeRouteRunner {

    private static final int BATCH_SIZE = 500;

    private final GameTradeRouteRepository routeRepository;
    private final GameVillageRepository villageRepository;
    private final GameWorldRepository worldRepository;
    private final GameTransportRepository transportRepository;
    private final GameMarketOfferRepository offerRepository;
    private final MissionTracker missionTracker;
    private final TransactionTemplate transactions;

    public TradeRouteRunner(GameTradeRouteRepository routeRepository, GameVillageRepository villageRepository,
                            GameWorldRepository worldRepository, GameTransportRepository transportRepository,
                            GameMarketOfferRepository offerRepository, MissionTracker missionTracker,
                            PlatformTransactionManager transactionManager) {
        this.routeRepository = routeRepository;
        this.villageRepository = villageRepository;
        this.worldRepository = worldRepository;
        this.transportRepository = transportRepository;
        this.offerRepository = offerRepository;
        this.missionTracker = missionTracker;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** @return how many routes sent merchants */
    public int run(Instant now) {
        List<UUID> ids = routeRepository.findIdsDue(now, PageRequest.of(0, BATCH_SIZE));
        int sent = 0;
        for (UUID id : ids) {
            try {
                Boolean ok = transactions.execute(status -> runOne(id, now));
                sent += Boolean.TRUE.equals(ok) ? 1 : 0;
            } catch (RuntimeException exception) {
                // Usually a clash with the player's own action; the next run tries again.
                log.debug("Trade route {} skipped", id, exception);
            }
        }
        return sent;
    }

    private boolean runOne(UUID routeId, Instant now) {
        GameTradeRoute route = routeRepository.findById(routeId).orElse(null);
        if (route == null || !route.isActive() || route.getNextRunAt().isAfter(now)) {
            return false;
        }
        GameVillage origin = villageRepository.findById(route.getOriginVillageId()).orElse(null);
        GameVillage target = villageRepository.findById(route.getTargetVillageId()).orElse(null);
        if (origin == null || target == null
                || !route.getPlayerId().equals(origin.getPlayerId()) || !route.getPlayerId().equals(target.getPlayerId())) {
            // One of the villages changed hands: the route has no meaning any more.
            routeRepository.delete(route);
            return false;
        }
        GameWorld world = worldRepository.findById(route.getWorldId()).orElseThrow();
        if (world.isEnded()) {
            route.setActive(false);
            return false;
        }
        VillageEngine.synchronize(origin, world.getSpeed(), now);
        int level = origin.level(BuildingType.MARKET);
        String status;
        Resources cargo = new Resources(0, 0, 0);
        if (level <= 0) {
            status = "NO_MARKET";
        } else {
            long busy = transportRepository.merchantsOut(origin.getId()) + offerRepository.merchantsReserved(origin.getId());
            int free = (int) Math.max(0, MarketRules.merchants(level) - busy);
            Resources stock = new Resources((long) Math.floor(origin.getWood()), (long) Math.floor(origin.getStone()),
                    (long) Math.floor(origin.getIron()));
            cargo = TradeRoutes.shipment(new Resources(route.getWood(), route.getStone(), route.getIron()), stock,
                    new Resources(route.getKeepWood(), route.getKeepStone(), route.getKeepIron()), free);
            long total = cargo.wood() + cargo.stone() + cargo.iron();
            if (total > 0) {
                status = "SENT";
            } else {
                status = free <= 0 ? "NO_MERCHANTS" : "NO_RESOURCES";
            }
        }
        long total = cargo.wood() + cargo.stone() + cargo.iron();
        if (total > 0) {
            VillageEngine.pay(origin, cargo);
            villageRepository.save(origin);
            double distance = CombatResolver.distance(origin.getX(), origin.getY(), target.getX(), target.getY());
            transportRepository.save(GameTransport.builder()
                    .worldId(origin.getWorldId())
                    .originVillageId(origin.getId())
                    .targetVillageId(target.getId())
                    .status(GameTransport.Status.OUTBOUND)
                    .wood(cargo.wood())
                    .stone(cargo.stone())
                    .iron(cargo.iron())
                    .coins(0)
                    .merchants(MarketRules.merchantsFor(total))
                    .sentAt(now)
                    .arrivesAt(now.plusMillis(MarketRules.travelMillis(distance, world.getUnitSpeed())))
                    .trade(false)
                    .build());
            missionTracker.add(route.getPlayerId(), Missions.Metric.TRADE, total, now);
        }
        route.setLastRunAt(now);
        route.setLastStatus(status);
        route.setLastSent(total);
        Duration wait = Duration.ofMinutes(total > 0
                ? route.getIntervalMinutes()
                : Math.min(route.getIntervalMinutes(), TradeRoutes.RETRY_MINUTES));
        route.setNextRunAt(now.plus(wait));
        routeRepository.save(route);
        return total > 0;
    }
}
