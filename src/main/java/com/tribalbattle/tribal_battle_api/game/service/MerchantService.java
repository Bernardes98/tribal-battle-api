package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.MerchantDtos.Goods;
import com.tribalbattle.tribal_battle_api.game.dto.MerchantDtos.MerchantResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MerchantDtos.Offer;
import com.tribalbattle.tribal_battle_api.game.entity.GameMerchantDeal;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameMerchantDealRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * A merchant who passes through each world every 8 hours and stays for 3. He brings three trades
 * at better rates than the market; each can be taken once per player and only while his stock lasts
 * for the whole world. Worlds without events have no merchant.
 */
@Service
@RequiredArgsConstructor
public class MerchantService {

    static final Duration CYCLE = Duration.ofHours(8);
    static final Duration STAY = Duration.ofHours(3);
    static final long[] GIVE = {500, 1000, 2000};
    static final int[] STOCK = {30, 20, 10};
    static final String[] RESOURCES = {"WOOD", "STONE", "IRON"};
    static final String[] NAMES = {"Bartolo, o mascate", "Inês das Sedas", "Velho Odric", "Mira, a caravaneira", "Tomé Sal-e-Pimenta"};

    private final GameAccess access;
    private final GameMerchantDealRepository dealRepository;
    private final GameVillageRepository villageRepository;

    /** Index of the visit running (or last run) at {@code now}, and whether he is still here. */
    public record Visit(long index, boolean present, Instant leavesAt, Instant nextAt) {
    }

    public static Visit visitAt(UUID worldId, Instant now) {
        long cycle = CYCLE.toMillis();
        long offset = Math.floorMod(worldId.getLeastSignificantBits(), cycle);
        long since = now.toEpochMilli() - offset;
        long index = Math.floorDiv(since, cycle);
        long start = index * cycle + offset;
        boolean present = since - index * cycle < STAY.toMillis();
        return new Visit(index, present, Instant.ofEpochMilli(start + STAY.toMillis()), Instant.ofEpochMilli(start + cycle));
    }

    /** The three trades of a visit, the same for everyone in the world. */
    static List<long[]> offersOf(UUID worldId, long visit) {
        Random random = new Random(worldId.getMostSignificantBits() ^ (visit * 0x9E3779B97F4A7C15L));
        List<long[]> offers = new ArrayList<>();
        for (int i = 0; i < GIVE.length; i++) {
            int give = random.nextInt(3);
            int get = (give + 1 + random.nextInt(2)) % 3;
            long rateTenths = 15 + random.nextInt(5); // 1.5 to 1.9
            long getAmount = GIVE[i] * rateTenths / 10;
            offers.add(new long[]{give, GIVE[i], get, getAmount, rateTenths});
        }
        return offers;
    }

    @Transactional(readOnly = true)
    public MerchantResponse view(String authorizationHeader, UUID villageId) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        return response(context.world(), context.player().getId(), context.village(), context.now());
    }

    @Transactional
    public MerchantResponse trade(String authorizationHeader, UUID villageId, int offerIndex) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(context.world());
        GameWorld world = context.world();
        if (!world.eventsOn()) {
            throw GameException.conflict("MERCHANT_AWAY", "Não há mercador viajante neste mundo.");
        }
        Visit visit = visitAt(world.getId(), context.now());
        if (!visit.present()) {
            throw GameException.conflict("MERCHANT_AWAY", "O mercador já foi embora. Ele volta em breve.");
        }
        if (offerIndex < 0 || offerIndex >= GIVE.length) {
            throw GameException.notFound("MERCHANT_OFFER_NOT_FOUND", "Oferta não encontrada.");
        }
        UUID playerId = context.player().getId();
        if (dealRepository.existsByPlayerIdAndVisitAndOffer(playerId, visit.index(), offerIndex)) {
            throw GameException.conflict("MERCHANT_TAKEN", "Você já fez esta troca nesta visita.");
        }
        if (dealRepository.countByWorldIdAndVisitAndOffer(world.getId(), visit.index(), offerIndex) >= STOCK[offerIndex]) {
            throw GameException.conflict("MERCHANT_SOLD_OUT", "O mercador não tem mais desta mercadoria.");
        }
        long[] offer = offersOf(world.getId(), visit.index()).get(offerIndex);
        GameVillage village = context.village();
        if (amount(village, (int) offer[0]) < offer[1]) {
            throw GameException.conflict("NOT_ENOUGH_RESOURCES", "Recursos insuficientes.");
        }
        long cap = VillageEngine.storageCapacity(village);
        add(village, (int) offer[0], -offer[1]);
        set(village, (int) offer[2], Math.max(amount(village, (int) offer[2]), Math.min(cap, amount(village, (int) offer[2]) + offer[3])));
        villageRepository.save(village);
        dealRepository.save(GameMerchantDeal.builder()
                .worldId(world.getId())
                .playerId(playerId)
                .visit(visit.index())
                .offer(offerIndex)
                .createdAt(context.now())
                .build());
        return response(world, playerId, village, context.now());
    }

    private MerchantResponse response(GameWorld world, UUID playerId, GameVillage village, Instant now) {
        Visit visit = visitAt(world.getId(), now);
        if (!world.eventsOn()) {
            return new MerchantResponse(false, false, null, null, null, List.of());
        }
        String name = NAMES[(int) Math.floorMod(visit.index(), (long) NAMES.length)];
        if (!visit.present()) {
            return new MerchantResponse(true, false, name, null, visit.nextAt(), List.of());
        }
        Set<Integer> taken = dealRepository.findAllByPlayerIdAndVisit(playerId, visit.index()).stream()
                .map(GameMerchantDeal::getOffer).collect(Collectors.toSet());
        List<long[]> raw = offersOf(world.getId(), visit.index());
        List<Offer> offers = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) {
            long[] o = raw.get(i);
            int left = (int) Math.max(0, STOCK[i] - dealRepository.countByWorldIdAndVisitAndOffer(world.getId(), visit.index(), i));
            offers.add(new Offer(i, new Goods(RESOURCES[(int) o[0]], o[1]), new Goods(RESOURCES[(int) o[2]], o[3]), o[4] / 10.0,
                    left, STOCK[i], taken.contains(i), amount(village, (int) o[0]) >= o[1]));
        }
        return new MerchantResponse(true, true, name, visit.leavesAt(), visit.nextAt(), offers);
    }

    private static double amount(GameVillage v, int resource) {
        return switch (resource) {
            case 0 -> v.getWood();
            case 1 -> v.getStone();
            default -> v.getIron();
        };
    }

    private static void set(GameVillage v, int resource, double value) {
        switch (resource) {
            case 0 -> v.setWood(value);
            case 1 -> v.setStone(value);
            default -> v.setIron(value);
        }
    }

    private static void add(GameVillage v, int resource, double delta) {
        set(v, resource, amount(v, resource) + delta);
    }
}
