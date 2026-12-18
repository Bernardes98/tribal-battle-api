package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.CourtResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.NextResearchLevel;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.ResearchBonuses;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.ResearchOrderResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.ResearchResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.TechnologyResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.Technology;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.service.GameAccess.VillageContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Forge and village research, and gold coins minted by the Royal Court.
 */
@Service
@RequiredArgsConstructor
public class ResearchService {

    private final GameAccess access;
    private final GameVillageRepository villageRepository;
    private final EmissaryPricing pricing;

    // ------------------------------------------------------------ research

    @Transactional(readOnly = true)
    public ResearchResponse research(String authorizationHeader, UUID villageId) {
        return toResearch(access.ownVillage(authorizationHeader, villageId));
    }

    @Transactional
    public ResearchResponse start(String authorizationHeader, UUID villageId, String code) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(ctx.world());
        VillageEngine.enqueueResearch(ctx.village(), parse(code), ctx.world().getSpeed(), ctx.now());
        villageRepository.saveAndFlush(ctx.village());
        return toResearch(ctx);
    }

    @Transactional
    public ResearchResponse cancel(String authorizationHeader, UUID villageId, UUID orderId) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        VillageEngine.cancelResearch(ctx.village(), orderId);
        villageRepository.saveAndFlush(ctx.village());
        return toResearch(ctx);
    }

    private ResearchResponse toResearch(VillageContext ctx) {
        GameVillage village = ctx.village();
        double speed = ctx.world().getSpeed();
        List<TechnologyResponse> technologies = Arrays.stream(Technology.values())
                .map(technology -> {
                    int queued = VillageEngine.queuedResearchLevel(village, technology);
                    int nextLevel = queued + 1;
                    NextResearchLevel next = nextLevel > technology.maxLevel()
                            ? null
                            : new NextResearchLevel(
                                    nextLevel,
                                    amounts(technology.costFor(nextLevel)),
                                    technology.secondsFor(nextLevel, speed),
                                    technology.requiredBuildingLevel(nextLevel)
                            );
                    return new TechnologyResponse(
                            technology.name(),
                            technology.label(),
                            technology.description(),
                            technology.category().name(),
                            technology.unit() == null ? null : technology.unit().name(),
                            technology.building().name(),
                            technology.prerequisite() == null ? null : technology.prerequisite().name(),
                            village.researchLevel(technology),
                            queued,
                            technology.maxLevel(),
                            next,
                            VillageEngine.researchBlocker(village, technology)
                    );
                })
                .toList();
        List<ResearchOrderResponse> queue = village.getResearchOrders().stream()
                .sorted(Comparator.comparing(order -> order.getFinishesAt()))
                .map(order -> new ResearchOrderResponse(
                        order.getId(),
                        order.getTechnology().name(),
                        order.getTechnology().label(),
                        order.getTechnology().category().name(),
                        order.getTargetLevel(),
                        order.getStartedAt(),
                        order.getFinishesAt()
                ))
                .toList();
        ResearchBonuses bonuses = new ResearchBonuses(
                Technology.ARMS_PER_LEVEL * village.researchLevel(Technology.ARMS),
                Technology.ARMOR_PER_LEVEL * village.researchLevel(Technology.ARMOR),
                Technology.HARVEST_PER_LEVEL * village.researchLevel(Technology.HARVEST),
                Technology.GRANARY_PER_LEVEL * village.researchLevel(Technology.GRANARY),
                1 - VillageEngine.travelFactor(village),
                Technology.CARPENTRY_PER_LEVEL * village.researchLevel(Technology.CARPENTRY)
        );
        return new ResearchResponse(
                village.getId(),
                village.level(BuildingType.FORGE),
                village.level(BuildingType.HALL),
                ctx.now(),
                bonuses,
                technologies,
                queue
        );
    }

    // --------------------------------------------------------------- coins

    @Transactional(readOnly = true)
    public CourtResponse court(String authorizationHeader, UUID villageId) {
        return toCourt(access.ownVillage(authorizationHeader, villageId));
    }

    @Transactional
    public CourtResponse mint(String authorizationHeader, UUID villageId, int amount) {
        VillageContext ctx = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(ctx.world());
        GameVillage village = ctx.village();
        if (village.level(BuildingType.COURT) < 1) {
            throw GameException.conflict("MINT_NO_COURT", "Construa o Paço Real para cunhar moedas.");
        }
        if (amount <= 0) {
            throw GameException.badRequest("MINT_INVALID_AMOUNT", "Quantidade inválida.");
        }
        Resources cost = GameFormulas.COIN_COST.times(amount);
        if (!VillageEngine.canAfford(village, cost)) {
            throw GameException.conflict("MINT_RESOURCES", "Recursos insuficientes para cunhar " + amount + " moeda(s).");
        }
        VillageEngine.pay(village, cost);
        village.setCoins(village.coinCount() + amount);
        villageRepository.saveAndFlush(village);
        return toCourt(ctx);
    }

    private CourtResponse toCourt(VillageContext ctx) {
        GameVillage village = ctx.village();
        EmissaryPricing.Standing standing = pricing.standing(ctx.player().getId());
        Resources coin = GameFormulas.COIN_COST;
        long mintable = Math.min(
                (long) Math.floor(village.getWood()) / coin.wood(),
                Math.min((long) Math.floor(village.getStone()) / coin.stone(), (long) Math.floor(village.getIron()) / coin.iron())
        );
        return new CourtResponse(
                village.getId(),
                village.level(BuildingType.COURT),
                village.coinCount(),
                amounts(coin),
                village.level(BuildingType.COURT) < 1 ? 0 : (int) Math.max(0, mintable),
                standing.emissaries(),
                standing.villages(),
                standing.coinsFor(1),
                amounts(UnitType.EMISSARY.cost())
        );
    }

    private static Technology parse(String code) {
        try {
            return Technology.valueOf(code.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw GameException.badRequest("UNKNOWN_TECHNOLOGY", "Pesquisa desconhecida.");
        }
    }

    private static ResourceAmounts amounts(Resources resources) {
        return new ResourceAmounts(resources.wood(), resources.stone(), resources.iron());
    }
}
