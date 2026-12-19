package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.CreateOfferRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.MarketPreviewResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.MarketResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.OfferResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.SendResourcesRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.TransportResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameMarketOffer;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTransport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameMarketOfferRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTransportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.MarketRules;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import com.tribalbattle.tribal_battle_api.game.rules.ResourceType;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.service.GameAccess.VillageContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Merchants: sending resources between villages and trading through offers.
 */
@Service
@RequiredArgsConstructor
public class MarketService {

    private final GameAccess access;
    private final AccountLinks accountLinks;
    private final MissionTracker missionTracker;
    private final GameVillageRepository villageRepository;
    private final GamePlayerRepository playerRepository;
    private final GameTransportRepository transportRepository;
    private final GameMarketOfferRepository offerRepository;

    @Transactional(readOnly = true)
    public MarketResponse market(String authorizationHeader, UUID villageId) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        return marketOf(ctx.village());
    }

    @Transactional(readOnly = true)
    public MarketPreviewResponse preview(String authorizationHeader, UUID villageId, UUID targetVillageId) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        GameVillage target = requireTarget(ctx.village(), targetVillageId);
        double distance = distance(ctx.village(), target);
        return new MarketPreviewResponse(
                refs(List.of(target)).get(target.getId()),
                distance,
                MarketRules.travelMillis(distance, ctx.world().getUnitSpeed())
        );
    }

    @Transactional
    public MarketResponse send(String authorizationHeader, UUID villageId, SendResourcesRequest request) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(ctx.world());
        GameVillage village = ctx.village();
        GameVillage target = requireTarget(village, request.targetVillageId());
        if (target.getPlayerId() == null) {
            throw GameException.badRequest("INVALID_TARGET", "Mercadores só negociam com aldeias de jogadores.");
        }
        long total = request.wood() + request.stone() + request.iron();
        int coins = request.coins() == null ? 0 : request.coins();
        if (total <= 0 && coins <= 0) {
            throw GameException.badRequest("NOTHING_TO_SEND", "Escolha quanto enviar.");
        }
        if (!target.getPlayerId().equals(village.getPlayerId())) {
            accountLinks.requireNotLinked(ctx.player(), playerRepository.findById(target.getPlayerId()).orElseThrow(), "enviar recursos para");
        }
        if (coins > 0 && !target.getPlayerId().equals(village.getPlayerId())) {
            throw GameException.badRequest("COINS_OWN_VILLAGES_ONLY", "Moedas de ouro só viajam entre as suas aldeias.");
        }
        if (coins > village.coinCount()) {
            throw GameException.conflict("NOT_ENOUGH_COINS", "Moedas de ouro insuficientes.");
        }
        Resources cargo = new Resources(request.wood(), request.stone(), request.iron());
        if (!VillageEngine.canAfford(village, cargo)) {
            throw GameException.conflict("NOT_ENOUGH_RESOURCES", "Recursos insuficientes.");
        }
        int merchants = MarketRules.merchantsFor(total) + coins * GameFormulas.MERCHANTS_PER_COIN;
        requireMerchants(village, merchants);

        VillageEngine.pay(village, cargo);
        village.setCoins(village.coinCount() - coins);
        villageRepository.save(village);
        double distance = distance(village, target);
        transportRepository.save(GameTransport.builder()
                .worldId(village.getWorldId())
                .originVillageId(village.getId())
                .targetVillageId(target.getId())
                .status(GameTransport.Status.OUTBOUND)
                .wood(request.wood())
                .stone(request.stone())
                .iron(request.iron())
                .coins(coins)
                .merchants(merchants)
                .sentAt(ctx.now())
                .arrivesAt(ctx.now().plusMillis(MarketRules.travelMillis(distance, ctx.world().getUnitSpeed())))
                .trade(false)
                .build());
        missionTracker.add(village.getPlayerId(), Missions.Metric.TRADE, total, ctx.now());
        return marketOf(village);
    }

    // -------------------------------------------------------------- offers

    @Transactional(readOnly = true)
    public List<OfferResponse> offers(String authorizationHeader, UUID villageId) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        GameVillage village = ctx.village();
        List<GameMarketOffer> offers = offerRepository
                .findTop200ByWorldIdAndVillageIdNotOrderByCreatedAtDesc(village.getWorldId(), village.getId());
        Map<UUID, GameVillage> villages = villageRepository
                .findAllById(offers.stream().map(GameMarketOffer::getVillageId).collect(Collectors.toSet()))
                .stream()
                .collect(Collectors.toMap(GameVillage::getId, Function.identity()));
        Map<UUID, VillageRefResponse> refs = refs(villages.values());
        return offers.stream()
                .filter(offer -> villages.containsKey(offer.getVillageId()))
                .map(offer -> {
                    double distance = distance(village, villages.get(offer.getVillageId()));
                    return toOffer(offer, refs.get(offer.getVillageId()), distance,
                            MarketRules.travelMillis(distance, ctx.world().getUnitSpeed()));
                })
                .sorted(Comparator.comparingDouble(OfferResponse::distance))
                .toList();
    }

    @Transactional
    public MarketResponse createOffer(String authorizationHeader, UUID villageId, CreateOfferRequest request) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(ctx.world());
        GameVillage village = ctx.village();
        ResourceType give = resource(request.offerResource());
        ResourceType want = resource(request.wantResource());
        if (give == want) {
            throw GameException.badRequest("SAME_RESOURCE", "Ofereça um recurso diferente do que pede.");
        }
        double ratio = (double) request.wantAmount() / request.offerAmount();
        if (ratio < MarketRules.MIN_RATIO || ratio > MarketRules.MAX_RATIO) {
            throw GameException.badRequest("INVALID_RATIO",
                    "A proporção da troca deve ficar entre 1:2 e 2:1.");
        }
        if (offerRepository.countByVillageId(village.getId()) >= MarketRules.MAX_OFFERS_PER_VILLAGE) {
            throw GameException.conflict("TOO_MANY_OFFERS",
                    "Limite de " + MarketRules.MAX_OFFERS_PER_VILLAGE + " ofertas por aldeia.");
        }
        Resources cost = single(give, request.offerAmount());
        if (!VillageEngine.canAfford(village, cost)) {
            throw GameException.conflict("NOT_ENOUGH_RESOURCES", "Recursos insuficientes.");
        }
        int merchants = MarketRules.merchantsFor(request.offerAmount());
        requireMerchants(village, merchants);

        VillageEngine.pay(village, cost);
        villageRepository.save(village);
        offerRepository.save(GameMarketOffer.builder()
                .worldId(village.getWorldId())
                .villageId(village.getId())
                .offerResource(give)
                .offerAmount(request.offerAmount())
                .wantResource(want)
                .wantAmount(request.wantAmount())
                .merchants(merchants)
                .createdAt(ctx.now())
                .build());
        offerRepository.flush();
        return marketOf(village);
    }

    @Transactional
    public MarketResponse cancelOffer(String authorizationHeader, UUID villageId, UUID offerId) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        GameVillage village = ctx.village();
        GameMarketOffer offer = offerRepository.findById(offerId)
                .filter(o -> o.getVillageId().equals(village.getId()))
                .orElseThrow(MarketService::offerNotFound);
        VillageEngine.refund(village, single(offer.getOfferResource(), offer.getOfferAmount()));
        offerRepository.delete(offer);
        offerRepository.flush();
        villageRepository.save(village);
        return marketOf(village);
    }

    /**
     * The buyer pays the asked resource; both sides' merchants leave at once.
     */
    @Transactional
    public MarketResponse acceptOffer(String authorizationHeader, UUID villageId, UUID offerId) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(ctx.world());
        GameVillage buyer = ctx.village();
        GameMarketOffer offer = offerRepository.findById(offerId)
                .filter(o -> o.getWorldId().equals(buyer.getWorldId()))
                .orElseThrow(MarketService::offerNotFound);
        if (offer.getVillageId().equals(buyer.getId())) {
            throw GameException.badRequest("OWN_OFFER", "Esta oferta é desta aldeia.");
        }
        GameVillage seller = villageRepository.findById(offer.getVillageId()).orElseThrow(MarketService::offerNotFound);
        if (seller.getPlayerId() != null && !seller.getPlayerId().equals(buyer.getPlayerId())) {
            accountLinks.requireNotLinked(ctx.player(), playerRepository.findById(seller.getPlayerId()).orElseThrow(), "negociar com");
        }
        Resources payment = single(offer.getWantResource(), offer.getWantAmount());
        if (!VillageEngine.canAfford(buyer, payment)) {
            throw GameException.conflict("NOT_ENOUGH_RESOURCES", "Recursos insuficientes.");
        }
        int buyerMerchants = MarketRules.merchantsFor(offer.getWantAmount());
        requireMerchants(buyer, buyerMerchants);

        VillageEngine.pay(buyer, payment);
        villageRepository.save(buyer);
        offerRepository.delete(offer);
        offerRepository.flush();

        long travel = MarketRules.travelMillis(distance(buyer, seller), ctx.world().getUnitSpeed());
        transportRepository.save(transport(seller, buyer, single(offer.getOfferResource(), offer.getOfferAmount()),
                offer.getMerchants(), ctx.now(), travel));
        transportRepository.save(transport(buyer, seller, payment, buyerMerchants, ctx.now(), travel));
        missionTracker.add(buyer.getPlayerId(), Missions.Metric.TRADE, offer.getWantAmount(), ctx.now());
        missionTracker.add(seller.getPlayerId(), Missions.Metric.TRADE, offer.getOfferAmount(), ctx.now());
        return marketOf(buyer);
    }

    // ------------------------------------------------------------- helpers

    private MarketResponse marketOf(GameVillage village) {
        int level = village.level(BuildingType.MARKET);
        int total = MarketRules.merchants(level);
        List<GameTransport> transports = transportRepository
                .findByOriginVillageIdOrTargetVillageIdOrderByArrivesAtAsc(village.getId(), village.getId())
                .stream()
                // Merchants walking home to another village are none of this village's business.
                .filter(t -> t.getOriginVillageId().equals(village.getId()) || t.getStatus() == GameTransport.Status.OUTBOUND)
                .toList();
        Set<UUID> ids = new HashSet<>();
        transports.forEach(t -> {
            ids.add(t.getOriginVillageId());
            ids.add(t.getTargetVillageId());
        });
        List<GameVillage> villages = villageRepository.findAllById(ids);
        Map<UUID, VillageRefResponse> refs = refs(villages);
        List<TransportResponse> transportResponses = transports.stream()
                .map(t -> new TransportResponse(
                        t.getId(),
                        !t.getOriginVillageId().equals(village.getId()) ? "INCOMING" : t.getStatus().name(),
                        refs.get(t.getOriginVillageId()),
                        refs.get(t.getTargetVillageId()),
                        t.getWood(),
                        t.getStone(),
                        t.getIron(),
                        t.getCoins() == null ? 0 : t.getCoins(),
                        t.getMerchants(),
                        Boolean.TRUE.equals(t.getTrade()),
                        t.getSentAt(),
                        t.getArrivesAt()))
                .toList();
        VillageRefResponse self = refs(List.of(village)).get(village.getId());
        List<OfferResponse> myOffers = offerRepository.findAllByVillageIdOrderByCreatedAtDesc(village.getId()).stream()
                .map(offer -> toOffer(offer, self, null, null))
                .toList();
        return new MarketResponse(
                level,
                total,
                available(village, total),
                MarketRules.CARRY_PER_MERCHANT,
                MarketRules.MIN_RATIO,
                MarketRules.MAX_RATIO,
                MarketRules.MAX_OFFERS_PER_VILLAGE,
                village.coinCount(),
                GameFormulas.MERCHANTS_PER_COIN,
                transportResponses,
                myOffers
        );
    }

    private int available(GameVillage village, int total) {
        long busy = transportRepository.merchantsOut(village.getId()) + offerRepository.merchantsReserved(village.getId());
        return (int) Math.max(0, total - busy);
    }

    private void requireMerchants(GameVillage village, int needed) {
        int level = village.level(BuildingType.MARKET);
        if (level <= 0) {
            throw GameException.conflict("NO_MARKET", "Construa um Mercado primeiro.");
        }
        int free = available(village, MarketRules.merchants(level));
        if (needed > free) {
            throw GameException.conflict("NOT_ENOUGH_MERCHANTS",
                    "Mercadores insuficientes: precisa de " + needed + ", disponíveis " + free + ".");
        }
    }

    private GameVillage requireTarget(GameVillage village, UUID targetVillageId) {
        GameVillage target = villageRepository.findById(targetVillageId)
                .filter(v -> v.getWorldId().equals(village.getWorldId()))
                .orElseThrow(() -> GameException.notFound("TARGET_NOT_FOUND", "Aldeia de destino não encontrada."));
        if (target.getId().equals(village.getId())) {
            throw GameException.badRequest("INVALID_TARGET", "Escolha outra aldeia.");
        }
        return target;
    }

    private static GameTransport transport(GameVillage from, GameVillage to, Resources cargo, int merchants,
                                           java.time.Instant now, long travel) {
        return GameTransport.builder()
                .worldId(from.getWorldId())
                .originVillageId(from.getId())
                .targetVillageId(to.getId())
                .status(GameTransport.Status.OUTBOUND)
                .wood(cargo.wood())
                .stone(cargo.stone())
                .iron(cargo.iron())
                .merchants(merchants)
                .sentAt(now)
                .arrivesAt(now.plusMillis(travel))
                .trade(true)
                .build();
    }

    private static OfferResponse toOffer(GameMarketOffer offer, VillageRefResponse village, Double distance, Long travel) {
        return new OfferResponse(offer.getId(), village, offer.getOfferResource().name(), offer.getOfferAmount(),
                offer.getWantResource().name(), offer.getWantAmount(), offer.getMerchants(),
                distance == null ? null : Math.round(distance * 10) / 10.0, travel, offer.getCreatedAt());
    }

    private Map<UUID, VillageRefResponse> refs(Collection<GameVillage> villages) {
        Set<UUID> playerIds = villages.stream().map(GameVillage::getPlayerId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<UUID, String> names = playerRepository.findAllById(playerIds).stream()
                .collect(Collectors.toMap(GamePlayer::getId, GamePlayer::getName));
        return villages.stream().collect(Collectors.toMap(GameVillage::getId, v -> new VillageRefResponse(
                v.getId(), v.getName(), v.getX(), v.getY(), v.getPlayerId() == null ? null : names.get(v.getPlayerId())),
                (a, b) -> a));
    }

    private static double distance(GameVillage a, GameVillage b) {
        return CombatResolver.distance(a.getX(), a.getY(), b.getX(), b.getY());
    }

    static Resources single(ResourceType type, long amount) {
        return switch (type) {
            case WOOD -> new Resources(amount, 0, 0);
            case STONE -> new Resources(0, amount, 0);
            case IRON -> new Resources(0, 0, amount);
        };
    }

    private static ResourceType resource(String name) {
        try {
            return ResourceType.valueOf(name.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw GameException.badRequest("UNKNOWN_RESOURCE", "Recurso desconhecido: " + name);
        }
    }

    private static GameException offerNotFound() {
        return GameException.notFound("OFFER_NOT_FOUND", "Oferta não encontrada ou já aceita.");
    }
}
