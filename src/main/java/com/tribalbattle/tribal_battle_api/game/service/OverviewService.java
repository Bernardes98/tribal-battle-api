package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.PopulationResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ProductionRates;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.OverviewDtos.OverviewResponse;
import com.tribalbattle.tribal_battle_api.game.dto.OverviewDtos.OverviewVillage;
import com.tribalbattle.tribal_battle_api.game.dto.OverviewDtos.QueueSummary;
import com.tribalbattle.tribal_battle_api.game.entity.BuildOrder;
import com.tribalbattle.tribal_battle_api.game.entity.GameCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.entity.ResearchOrder;
import com.tribalbattle.tribal_battle_api.game.repository.GameCommandRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.CommandType;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** All the player's villages in one table, synchronized to now like the village screen. */
@Service
@RequiredArgsConstructor
public class OverviewService {

    private final GameAccess access;
    private final GameVillageRepository villageRepository;
    private final GameCommandRepository commandRepository;

    /** Read-only: villages are synchronized in memory and not written back. */
    @Transactional(readOnly = true)
    public OverviewResponse overview(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        GameWorld world = access.requireWorld(worldId);
        GamePlayer player = access.requirePlayer(user, worldId);
        access.catchUp();
        Instant now = access.now();

        List<GameVillage> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId());
        Set<UUID> ids = villages.stream().map(GameVillage::getId).collect(Collectors.toSet());
        List<GameCommand> commands = ids.isEmpty() ? List.of()
                : commandRepository.findByOriginVillageIdInOrTargetVillageIdIn(ids, ids);

        List<OverviewVillage> rows = new ArrayList<>();
        long wood = 0, stone = 0, iron = 0;
        double woodRate = 0, stoneRate = 0, ironRate = 0;
        Map<String, Integer> totalUnits = new LinkedHashMap<>();
        int totalAttacks = 0;
        for (GameVillage village : villages) {
            VillageEngine.synchronize(village, world.getSpeed(), now);
            Resources stock = VillageEngine.stock(village);
            ResourceAmounts resources = new ResourceAmounts(stock.wood(), stock.stone(), stock.iron());
            ProductionRates production = new ProductionRates(
                    VillageEngine.productionPerHour(village, BuildingType.LUMBER_CAMP, world.getSpeed()),
                    VillageEngine.productionPerHour(village, BuildingType.QUARRY, world.getSpeed()),
                    VillageEngine.productionPerHour(village, BuildingType.IRON_MINE, world.getSpeed()));
            Map<String, Integer> units = new LinkedHashMap<>();
            for (UnitType unit : UnitType.values()) {
                int amount = village.unitCount(unit);
                units.put(unit.name(), amount);
                totalUnits.merge(unit.name(), amount, Integer::sum);
            }

            List<GameCommand> incomingAttacks = commands.stream()
                    .filter(command -> command.getType() == CommandType.ATTACK
                            && command.getTargetVillageId().equals(village.getId())
                            && !ids.contains(command.getOriginVillageId()))
                    .sorted(Comparator.comparing(GameCommand::getArrivesAt))
                    .toList();
            int incomingSupport = (int) commands.stream()
                    .filter(command -> command.getType() == CommandType.SUPPORT
                            && command.getTargetVillageId().equals(village.getId()))
                    .count();
            int movements = (int) commands.stream()
                    .filter(command -> command.getOriginVillageId().equals(village.getId()))
                    .count();

            rows.add(new OverviewVillage(
                    village.getId(), village.getName(), village.getX(), village.getY(),
                    VillageEngine.points(village),
                    resources, production,
                    VillageEngine.storageCapacity(village),
                    new PopulationResponse(VillageEngine.populationUsed(village), VillageEngine.populationCapacity(village)),
                    (int) Math.floor(village.getLoyalty()),
                    units,
                    buildQueue(village.getBuildOrders()),
                    recruitQueue(village.getRecruitOrders()),
                    researchQueue(village.getResearchOrders()),
                    VillageEngine.bedsUsed(village),
                    incomingAttacks.size(),
                    incomingAttacks.isEmpty() ? null : incomingAttacks.get(0).getArrivesAt(),
                    incomingSupport,
                    movements));

            wood += resources.wood();
            stone += resources.stone();
            iron += resources.iron();
            woodRate += production.wood();
            stoneRate += production.stone();
            ironRate += production.iron();
            totalAttacks += incomingAttacks.size();
        }
        return new OverviewResponse(now, rows, new ResourceAmounts(wood, stone, iron),
                new ProductionRates(woodRate, stoneRate, ironRate), totalUnits, totalAttacks);
    }

    private static QueueSummary buildQueue(List<BuildOrder> orders) {
        List<BuildOrder> sorted = orders.stream().sorted(Comparator.comparing(BuildOrder::getFinishesAt)).toList();
        if (sorted.isEmpty()) {
            return null;
        }
        BuildOrder current = sorted.get(0);
        return new QueueSummary(current.getBuilding().label(), current.getTargetLevel(), sorted.size(),
                current.getFinishesAt(), sorted.get(sorted.size() - 1).getFinishesAt());
    }

    /** Recruiting: {@code level} holds how many units of the current order are still to come. */
    private static QueueSummary recruitQueue(List<RecruitOrder> orders) {
        List<RecruitOrder> sorted = orders.stream().sorted(Comparator.comparing(RecruitOrder::getFinishesAt)).toList();
        if (sorted.isEmpty()) {
            return null;
        }
        RecruitOrder current = sorted.get(0);
        return new QueueSummary(current.getUnit().label(), current.getAmount() - current.getCompleted(), sorted.size(),
                current.getFinishesAt(), sorted.get(sorted.size() - 1).getFinishesAt());
    }

    private static QueueSummary researchQueue(List<ResearchOrder> orders) {
        List<ResearchOrder> sorted = orders.stream().sorted(Comparator.comparing(ResearchOrder::getFinishesAt)).toList();
        if (sorted.isEmpty()) {
            return null;
        }
        ResearchOrder current = sorted.get(0);
        return new QueueSummary(current.getTechnology().label(), current.getTargetLevel(), sorted.size(),
                current.getFinishesAt(), sorted.get(sorted.size() - 1).getFinishesAt());
    }
}
