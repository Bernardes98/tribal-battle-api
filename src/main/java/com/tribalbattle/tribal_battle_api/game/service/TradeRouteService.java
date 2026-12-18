package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TradeRouteDtos.TradeRouteRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TradeRouteDtos.TradeRouteResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TradeRouteDtos.TradeRoutesResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTradeRoute;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameTradeRouteRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.TradeRoutes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Trade routes: standing orders that ship resources between the player's own villages. */
@Service
@RequiredArgsConstructor
public class TradeRouteService {

    private final GameAccess access;
    private final GameTradeRouteRepository routeRepository;
    private final GameVillageRepository villageRepository;

    @Transactional(readOnly = true)
    public TradeRoutesResponse routes(String authorizationHeader, UUID worldId) {
        return response(player(authorizationHeader, worldId));
    }

    @Transactional
    public TradeRoutesResponse create(String authorizationHeader, UUID worldId, TradeRouteRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        GameAccess.requireOpen(access.requireWorld(worldId));
        if (routeRepository.countByPlayerId(player.getId()) >= TradeRoutes.MAX_ROUTES) {
            throw GameException.conflict("ROUTE_LIMIT", "Limite de " + TradeRoutes.MAX_ROUTES + " rotas de comércio.");
        }
        GameTradeRoute route = GameTradeRoute.builder()
                .worldId(worldId)
                .playerId(player.getId())
                .createdAt(access.now())
                .nextRunAt(access.now())
                .build();
        apply(route, player, request);
        routeRepository.save(route);
        return response(player);
    }

    @Transactional
    public TradeRoutesResponse update(String authorizationHeader, UUID worldId, UUID routeId, TradeRouteRequest request) {
        GamePlayer player = player(authorizationHeader, worldId);
        GameTradeRoute route = owned(player, routeId);
        boolean wasActive = route.isActive();
        apply(route, player, request);
        if (route.isActive() && (!wasActive || route.getNextRunAt().isAfter(access.now().plusSeconds(route.getIntervalMinutes() * 60L)))) {
            // Switched back on, or the interval got shorter than the wait: run soon.
            route.setNextRunAt(access.now());
        }
        routeRepository.save(route);
        return response(player);
    }

    @Transactional
    public TradeRoutesResponse delete(String authorizationHeader, UUID worldId, UUID routeId) {
        GamePlayer player = player(authorizationHeader, worldId);
        routeRepository.delete(owned(player, routeId));
        routeRepository.flush();
        return response(player);
    }

    private void apply(GameTradeRoute route, GamePlayer player, TradeRouteRequest request) {
        if (request == null || request.originVillageId() == null || request.targetVillageId() == null) {
            throw GameException.badRequest("ROUTE_VILLAGES", "Escolha a aldeia de origem e a de destino.");
        }
        if (request.originVillageId().equals(request.targetVillageId())) {
            throw GameException.badRequest("ROUTE_VILLAGES", "Origem e destino precisam ser aldeias diferentes.");
        }
        own(player, request.originVillageId());
        own(player, request.targetVillageId());
        ResourceAmounts send = request.send() == null ? new ResourceAmounts(0, 0, 0) : request.send();
        ResourceAmounts keep = request.keep() == null ? new ResourceAmounts(0, 0, 0) : request.keep();
        for (long value : new long[]{send.wood(), send.stone(), send.iron(), keep.wood(), keep.stone(), keep.iron()}) {
            if (value < 0 || value > TradeRoutes.MAX_AMOUNT) {
                throw GameException.badRequest("ROUTE_AMOUNT", "Quantidades entre 0 e 1.000.000.");
            }
        }
        if (send.wood() + send.stone() + send.iron() <= 0) {
            throw GameException.badRequest("ROUTE_AMOUNT", "Escolha quanto enviar a cada viagem.");
        }
        int interval = request.intervalMinutes() == null ? 0 : request.intervalMinutes();
        if (interval < TradeRoutes.MIN_INTERVAL_MINUTES || interval > TradeRoutes.MAX_INTERVAL_MINUTES) {
            throw GameException.badRequest("ROUTE_INTERVAL", "O intervalo vai de 1 a 24 horas.");
        }
        route.setOriginVillageId(request.originVillageId());
        route.setTargetVillageId(request.targetVillageId());
        route.setWood(send.wood());
        route.setStone(send.stone());
        route.setIron(send.iron());
        route.setKeepWood(keep.wood());
        route.setKeepStone(keep.stone());
        route.setKeepIron(keep.iron());
        route.setIntervalMinutes(interval);
        route.setActive(request.active() == null || request.active());
    }

    private void own(GamePlayer player, UUID villageId) {
        villageRepository.findById(villageId)
                .filter(v -> player.getId().equals(v.getPlayerId()))
                .orElseThrow(GameAccess::villageNotFound);
    }

    private GameTradeRoute owned(GamePlayer player, UUID routeId) {
        return routeRepository.findById(routeId)
                .filter(r -> r.getPlayerId().equals(player.getId()))
                .orElseThrow(() -> GameException.notFound("ROUTE_NOT_FOUND", "Rota de comércio não encontrada."));
    }

    private GamePlayer player(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        return access.requirePlayer(user, worldId);
    }

    private TradeRoutesResponse response(GamePlayer player) {
        List<GameTradeRoute> routes = routeRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
        Set<UUID> ids = new HashSet<>();
        routes.forEach(r -> {
            ids.add(r.getOriginVillageId());
            ids.add(r.getTargetVillageId());
        });
        Map<UUID, GameVillage> villages = villageRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(GameVillage::getId, Function.identity()));
        List<TradeRouteResponse> list = routes.stream()
                .map(r -> new TradeRouteResponse(
                        r.getId(),
                        ref(villages.get(r.getOriginVillageId()), player),
                        ref(villages.get(r.getTargetVillageId()), player),
                        new ResourceAmounts(r.getWood(), r.getStone(), r.getIron()),
                        new ResourceAmounts(r.getKeepWood(), r.getKeepStone(), r.getKeepIron()),
                        r.getIntervalMinutes(),
                        r.isActive(),
                        r.getNextRunAt(),
                        r.getLastRunAt(),
                        r.getLastStatus(),
                        r.getLastSent()))
                .toList();
        return new TradeRoutesResponse(list, TradeRoutes.MAX_ROUTES, TradeRoutes.MIN_INTERVAL_MINUTES, TradeRoutes.MAX_INTERVAL_MINUTES);
    }

    private static VillageRefResponse ref(GameVillage village, GamePlayer player) {
        return village == null ? null : new VillageRefResponse(village.getId(), village.getName(), village.getX(), village.getY(), player.getName());
    }
}
