package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.BuildOrder;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.entity.ResearchOrder;
import com.tribalbattle.tribal_battle_api.game.entity.WoundedGroup;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.QueueType;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.Technology;
import com.tribalbattle.tribal_battle_api.game.rules.TribeSkill;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pure game logic for one village. Time only advances when
 * {@link #synchronize(GameVillage, double, Instant)} is called, which
 * replays every queue event up to {@code now} in order.
 */
public final class VillageEngine {

    private static final double MILLIS_PER_HOUR = 3_600_000d;

    private VillageEngine() {
    }

    // ----------------------------------------------------------------- setup

    public static void initialize(GameVillage village, Instant now) {
        Map<BuildingType, Integer> buildings = new EnumMap<>(BuildingType.class);
        for (BuildingType building : BuildingType.values()) {
            buildings.put(building, building.startLevel());
        }
        village.setBuildings(buildings);
        village.setUnits(new EnumMap<>(UnitType.class));
        village.setWood((double) GameFormulas.STARTING_RESOURCES);
        village.setStone((double) GameFormulas.STARTING_RESOURCES);
        village.setIron((double) GameFormulas.STARTING_RESOURCES);
        village.setResourcesUpdatedAt(now);
        village.setLoyalty(GameFormulas.MAX_LOYALTY);
        village.setAwayPopulation(0);
        refreshPoints(village);
    }

    public static void refreshPoints(GameVillage village) {
        village.setPoints(points(village));
    }

    // ------------------------------------------------------------ time flow

    /**
     * Applies production, finished constructions and finished recruits up to {@code now}.
     */
    public static void synchronize(GameVillage village, double worldSpeed, Instant now) {
        // Constructions and research change production and storage, so each one is
        // applied at its own finishing time, in order.
        List<Object> due = new ArrayList<>();
        village.getBuildOrders().stream()
                .filter(order -> !order.getFinishesAt().isAfter(now))
                .forEach(due::add);
        village.getResearchOrders().stream()
                .filter(order -> !order.getFinishesAt().isAfter(now))
                .forEach(due::add);
        due.sort(Comparator.comparing(VillageEngine::finishOf));

        for (Object item : due) {
            accrue(village, worldSpeed, finishOf(item));
            if (item instanceof BuildOrder order) {
                village.getBuildings().put(order.getBuilding(), order.getTargetLevel());
                village.getBuildOrders().remove(order);
            } else if (item instanceof ResearchOrder order) {
                village.getResearch().put(order.getTechnology(), order.getTargetLevel());
                village.getResearchOrders().remove(order);
            }
        }

        accrue(village, worldSpeed, now);
        refreshPoints(village);

        // Healed units leave the Healing House and stand in the village again.
        for (WoundedGroup group : new ArrayList<>(village.getWounded())) {
            if (!group.getHealsAt().isAfter(now)) {
                village.getUnits().merge(group.getUnit(), group.getAmount(), Integer::sum);
                village.getWounded().remove(group);
            }
        }

        for (RecruitOrder order : new ArrayList<>(village.getRecruitOrders())) {
            long elapsed = Duration.between(order.getStartedAt(), now).toMillis();
            if (elapsed <= 0) {
                continue;
            }
            int done = (int) Math.min(order.getAmount(), elapsed / order.getUnitMillis());
            int delta = done - order.getCompleted();
            if (delta > 0) {
                village.getUnits().merge(order.getUnit(), delta, Integer::sum);
                order.setCompleted(done);
            }
            if (done >= order.getAmount()) {
                village.getRecruitOrders().remove(order);
            }
        }
    }

    private static Instant finishOf(Object item) {
        return item instanceof BuildOrder order
                ? order.getFinishesAt()
                : ((ResearchOrder) item).getFinishesAt();
    }

    private static void accrue(GameVillage village, double worldSpeed, Instant until) {
        Instant from = village.getResourcesUpdatedAt();
        if (!until.isAfter(from)) {
            return;
        }
        double hours = Duration.between(from, until).toMillis() / MILLIS_PER_HOUR;
        long cap = storageCapacity(village);

        village.setWood(grow(village.getWood(), productionPerHour(village, BuildingType.LUMBER_CAMP, worldSpeed) * hours, cap));
        village.setStone(grow(village.getStone(), productionPerHour(village, BuildingType.QUARRY, worldSpeed) * hours, cap));
        village.setIron(grow(village.getIron(), productionPerHour(village, BuildingType.IRON_MINE, worldSpeed) * hours, cap));
        double loyalty = village.getLoyalty() == null ? GameFormulas.MAX_LOYALTY : village.getLoyalty();
        village.setLoyalty(Math.min(GameFormulas.MAX_LOYALTY, loyalty + GameFormulas.LOYALTY_REGEN_PER_HOUR * worldSpeed * hours));
        village.setResourcesUpdatedAt(until);
    }

    private static double grow(double current, double gain, long cap) {
        if (current >= cap) {
            return current;
        }
        return Math.min(cap, current + gain);
    }

    // ------------------------------------------------------------- queries

    public static double productionPerHour(GameVillage village, BuildingType building, double worldSpeed) {
        return GameFormulas.productionPerHour(village.level(building), worldSpeed)
                * (1 + Technology.HARVEST_PER_LEVEL * village.researchLevel(Technology.HARVEST)
                        + TribeSkill.HARVEST.bonus(village.getTribeHarvest()));
    }

    public static long storageCapacity(GameVillage village) {
        return Math.round(GameFormulas.storageCapacity(village.level(BuildingType.WAREHOUSE))
                * (1 + Technology.GRANARY_PER_LEVEL * village.researchLevel(Technology.GRANARY)));
    }

    /** Multiplier on the travel time of troops leaving this village. */
    public static double travelFactor(GameVillage village) {
        return 1 - Technology.ROADS_PER_LEVEL * village.researchLevel(Technology.ROADS);
    }

    /** Extra attack (0.05 = +5%) of troops sent from this village. */
    public static double attackBonus(GameVillage village) {
        return Technology.ARMS_PER_LEVEL * village.researchLevel(Technology.ARMS) + TribeSkill.ATTACK.bonus(village.getTribeAttack());
    }

    /** Extra defense of every troop defending this village. */
    public static double defenseBonus(GameVillage village) {
        return Technology.ARMOR_PER_LEVEL * village.researchLevel(Technology.ARMOR) + TribeSkill.DEFENSE.bonus(village.getTribeDefense());
    }

    /** Construction time of a level, with the hall bonus and the master builders' guild. */
    public static long buildSeconds(GameVillage village, BuildingType building, int target, double worldSpeed) {
        long seconds = GameFormulas.buildSeconds(building, target, queuedLevel(village, BuildingType.HALL), worldSpeed);
        double factor = 1 - Technology.CARPENTRY_PER_LEVEL * village.researchLevel(Technology.CARPENTRY);
        return Math.max(1, Math.round(seconds * factor));
    }

    /** Whether the village may recruit the unit as far as research goes. */
    public static boolean isResearched(GameVillage village, UnitType unit) {
        Technology technology = Technology.forUnit(unit);
        return technology == null || village.researchLevel(technology) >= 1;
    }

    /** Level the research will have once its queued order finishes. */
    public static int queuedResearchLevel(GameVillage village, Technology technology) {
        return village.getResearchOrders().stream()
                .filter(order -> order.getTechnology() == technology)
                .mapToInt(ResearchOrder::getTargetLevel)
                .max()
                .orElse(village.researchLevel(technology));
    }

    /** Why the next level of {@code technology} cannot be researched now, or null if it can. */
    public static String researchBlocker(GameVillage village, Technology technology) {
        int target = queuedResearchLevel(village, technology) + 1;
        if (target > technology.maxLevel()) {
            return "MAX_LEVEL";
        }
        if (village.level(technology.building()) < technology.requiredBuildingLevel(target)) {
            return "BUILDING";
        }
        Technology prerequisite = technology.prerequisite();
        if (prerequisite != null && village.researchLevel(prerequisite) < 1) {
            return "PREREQUISITE";
        }
        boolean busy = village.getResearchOrders().stream()
                .anyMatch(order -> order.getTechnology().category() == technology.category());
        if (busy) {
            return "BUSY";
        }
        Resources cost = technology.costFor(target);
        if (exceedsStorage(village, cost)) {
            return "STORAGE";
        }
        if (!canAfford(village, cost)) {
            return "RESOURCES";
        }
        return null;
    }

    public static int populationCapacity(GameVillage village) {
        return GameFormulas.populationCapacity(village.level(BuildingType.HOMESTEAD));
    }

    /**
     * Population used by buildings (including queued levels) and units
     * (including units still in recruitment).
     */
    public static int populationUsed(GameVillage village) {
        int used = populationOfBuildings(village);
        for (Map.Entry<UnitType, Integer> entry : village.getUnits().entrySet()) {
            used += entry.getKey().population() * entry.getValue();
        }
        for (RecruitOrder order : village.getRecruitOrders()) {
            used += order.getUnit().population() * order.remaining();
        }
        used += bedsUsed(village);
        return used + (village.getAwayPopulation() == null ? 0 : village.getAwayPopulation());
    }

    /** Population taken by buildings, counting levels already in the queue. */
    public static int populationOfBuildings(GameVillage village) {
        int used = 0;
        for (BuildingType building : BuildingType.values()) {
            used += building.populationAt(queuedLevel(village, building));
        }
        return used;
    }

    // ------------------------------------------------------------ healing house

    /** Population of the wounded lying in the Healing House. */
    public static int bedsUsed(GameVillage village) {
        return village.getWounded().stream().mapToInt(group -> group.getUnit().population() * group.getAmount()).sum();
    }

    public static int beds(GameVillage village) {
        return GameFormulas.hospitalBeds(village.level(BuildingType.HOSPITAL));
    }

    /**
     * Takes in part of the units this village lost in a battle: {@link GameFormulas#WOUNDED_SHARE} of each
     * type, as long as there are free beds. Heroes and emissaries never come back. Returns who was taken in.
     */
    public static Map<UnitType, Integer> admitWounded(GameVillage village, Map<UnitType, Integer> lost, Instant at, double worldSpeed) {
        Map<UnitType, Integer> admitted = new java.util.EnumMap<>(UnitType.class);
        int free = beds(village) - bedsUsed(village);
        if (free <= 0) {
            return admitted;
        }
        Instant healsAt = at.plusMillis(Math.round(GameFormulas.HEAL_TIME.toMillis() / worldSpeed));
        for (Map.Entry<UnitType, Integer> entry : lost.entrySet()) {
            UnitType unit = entry.getKey();
            if (unit == UnitType.HERO || unit == UnitType.EMISSARY) {
                continue;
            }
            int amount = Math.min((int) Math.floor(entry.getValue() * GameFormulas.WOUNDED_SHARE), free / unit.population());
            if (amount <= 0) {
                continue;
            }
            free -= amount * unit.population();
            admitted.put(unit, amount);
            village.getWounded().add(WoundedGroup.builder()
                    .village(village)
                    .unit(unit)
                    .amount(amount)
                    .woundedAt(at)
                    .healsAt(healsAt)
                    .build());
        }
        return admitted;
    }

    /** Level the building will have once its queued orders finish. */
    public static int queuedLevel(GameVillage village, BuildingType building) {
        return village.getBuildOrders().stream()
                .filter(order -> order.getBuilding() == building)
                .mapToInt(BuildOrder::getTargetLevel)
                .max()
                .orElse(village.level(building));
    }

    public static int points(GameVillage village) {
        int points = 0;
        for (BuildingType building : BuildingType.values()) {
            points += building.pointsAt(village.level(building));
        }
        return points;
    }

    public static Resources stock(GameVillage village) {
        return new Resources(
                (long) Math.floor(village.getWood()),
                (long) Math.floor(village.getStone()),
                (long) Math.floor(village.getIron())
        );
    }

    /** Requirements not yet met by current (not queued) building levels. */
    public static Map<BuildingType, Integer> missingRequirements(GameVillage village, BuildingType building) {
        Map<BuildingType, Integer> missing = new EnumMap<>(BuildingType.class);
        building.requirements().forEach((required, level) -> {
            if (village.level(required) < level) {
                missing.put(required, level);
            }
        });
        return missing;
    }

    /**
     * Why the next level of {@code building} cannot be queued right now, or null if it can.
     */
    public static String upgradeBlocker(GameVillage village, BuildingType building) {
        int target = queuedLevel(village, building) + 1;
        if (target > building.maxLevel()) {
            return "MAX_LEVEL";
        }
        if (village.getBuildOrders().size() >= GameFormulas.MAX_BUILD_QUEUE) {
            return "QUEUE_FULL";
        }
        if (!missingRequirements(village, building).isEmpty()) {
            return "REQUIREMENTS";
        }
        int extraPopulation = building.populationAt(target) - building.populationAt(target - 1);
        if (populationUsed(village) + extraPopulation > populationCapacity(village)) {
            return "POPULATION";
        }
        Resources cost = building.costFor(target);
        if (exceedsStorage(village, cost)) {
            return "STORAGE";
        }
        if (!canAfford(village, cost)) {
            return "RESOURCES";
        }
        return null;
    }

    // ------------------------------------------------------------- actions

    public static BuildOrder enqueueBuild(GameVillage village, BuildingType building, double worldSpeed, Instant now) {
        String blocker = upgradeBlocker(village, building);
        if (blocker != null) {
            throw GameException.conflict("BUILD_" + blocker, buildBlockerMessage(blocker, building));
        }

        int target = queuedLevel(village, building) + 1;
        Resources cost = building.costFor(target);
        // Hall bonus uses the hall level the construction will start with.
        long seconds = buildSeconds(village, building, target, worldSpeed);

        Instant start = village.getBuildOrders().stream()
                .map(BuildOrder::getFinishesAt)
                .max(Comparator.naturalOrder())
                .filter(last -> last.isAfter(now))
                .orElse(now);

        pay(village, cost);

        BuildOrder order = BuildOrder.builder()
                .village(village)
                .building(building)
                .targetLevel(target)
                .startedAt(start)
                .finishesAt(start.plusSeconds(seconds))
                .costWood(cost.wood())
                .costStone(cost.stone())
                .costIron(cost.iron())
                .build();
        village.getBuildOrders().add(order);
        return order;
    }

    public static void cancelBuild(GameVillage village, UUID orderId, Instant now) {
        BuildOrder order = village.getBuildOrders().stream()
                .filter(candidate -> candidate.getId().equals(orderId))
                .findFirst()
                .orElseThrow(() -> GameException.notFound("BUILD_ORDER_NOT_FOUND", "Construção não encontrada na fila."));

        boolean higherQueued = village.getBuildOrders().stream()
                .anyMatch(other -> other.getBuilding() == order.getBuilding()
                        && other.getTargetLevel() > order.getTargetLevel());
        if (higherQueued) {
            throw GameException.conflict(
                    "BUILD_CANCEL_HIGHER_FIRST",
                    "Cancele primeiro o nível mais alto deste edifício."
            );
        }

        village.getBuildOrders().remove(order);
        refund(village, new Resources(order.getCostWood(), order.getCostStone(), order.getCostIron()));

        List<BuildOrder> remaining = new ArrayList<>(village.getBuildOrders());
        remaining.sort(Comparator.comparing(BuildOrder::getStartedAt));
        Instant cursor = now;
        for (BuildOrder pending : remaining) {
            if (!pending.getStartedAt().isAfter(now)) {
                cursor = pending.getFinishesAt();
                continue;
            }
            Duration duration = Duration.between(pending.getStartedAt(), pending.getFinishesAt());
            pending.setStartedAt(cursor);
            pending.setFinishesAt(cursor.plus(duration));
            cursor = pending.getFinishesAt();
        }
    }

    public static RecruitOrder enqueueRecruit(
            GameVillage village,
            UnitType unit,
            int amount,
            double worldSpeed,
            Instant now
    ) {
        if (amount <= 0) {
            throw GameException.badRequest("RECRUIT_INVALID_AMOUNT", "Quantidade inválida.");
        }
        int buildingLevel = village.level(unit.building());
        if (buildingLevel < unit.requiredLevel()) {
            throw GameException.conflict(
                    "RECRUIT_REQUIREMENTS",
                    unit.label() + " requer " + unit.building().label() + " nível " + unit.requiredLevel() + "."
            );
        }
        if (!isResearched(village, unit)) {
            throw GameException.conflict(
                    "RECRUIT_RESEARCH",
                    unit.label() + " precisa ser pesquisado na Forja."
            );
        }
        List<RecruitOrder> queue = ordersIn(village, unit.queue());
        if (queue.size() >= GameFormulas.MAX_RECRUIT_ORDERS_PER_QUEUE) {
            throw GameException.conflict("RECRUIT_QUEUE_FULL", "A fila de recrutamento está cheia.");
        }
        if (populationUsed(village) + (long) unit.population() * amount > populationCapacity(village)) {
            throw GameException.conflict("RECRUIT_POPULATION", "População insuficiente. Amplie a Fazenda.");
        }
        Resources cost = unit.cost().times(amount);
        if (!canAfford(village, cost)) {
            throw GameException.conflict("RECRUIT_RESOURCES", "Recursos insuficientes.");
        }

        long unitMillis = GameFormulas.recruitMillisPerUnit(unit, buildingLevel, worldSpeed);
        Instant start = queue.stream()
                .map(RecruitOrder::getFinishesAt)
                .max(Comparator.naturalOrder())
                .filter(last -> last.isAfter(now))
                .orElse(now);

        pay(village, cost);

        RecruitOrder order = RecruitOrder.builder()
                .village(village)
                .unit(unit)
                .queue(unit.queue())
                .amount(amount)
                .completed(0)
                .unitMillis(unitMillis)
                .startedAt(start)
                .finishesAt(start.plusMillis(unitMillis * amount))
                .build();
        village.getRecruitOrders().add(order);
        return order;
    }

    public static ResearchOrder enqueueResearch(GameVillage village, Technology technology, double worldSpeed, Instant now) {
        String blocker = researchBlocker(village, technology);
        if (blocker != null) {
            throw GameException.conflict("RESEARCH_" + blocker, researchBlockerMessage(blocker, technology, queuedResearchLevel(village, technology) + 1));
        }
        int target = queuedResearchLevel(village, technology) + 1;
        Resources cost = technology.costFor(target);
        pay(village, cost);
        ResearchOrder order = ResearchOrder.builder()
                .village(village)
                .technology(technology)
                .targetLevel(target)
                .startedAt(now)
                .finishesAt(now.plusSeconds(technology.secondsFor(target, worldSpeed)))
                .costWood(cost.wood())
                .costStone(cost.stone())
                .costIron(cost.iron())
                .build();
        village.getResearchOrders().add(order);
        return order;
    }

    /** Stops a research and gives back its full cost. */
    public static void cancelResearch(GameVillage village, UUID orderId) {
        ResearchOrder order = village.getResearchOrders().stream()
                .filter(candidate -> candidate.getId().equals(orderId))
                .findFirst()
                .orElseThrow(() -> GameException.notFound("RESEARCH_ORDER_NOT_FOUND", "Pesquisa não encontrada."));
        village.getResearchOrders().remove(order);
        refund(village, new Resources(order.getCostWood(), order.getCostStone(), order.getCostIron()));
    }

    private static String researchBlockerMessage(String blocker, Technology technology, int target) {
        return switch (blocker) {
            case "MAX_LEVEL" -> technology.label() + " já está no nível máximo.";
            case "BUSY" -> technology.category() == Technology.Category.FORGE
                    ? "A Forja já está pesquisando algo."
                    : "O Salão do Clã já está pesquisando algo.";
            case "BUILDING" -> technology.label() + " requer " + technology.building().label() + " nível "
                    + technology.requiredBuildingLevel(target) + ".";
            case "PREREQUISITE" -> technology.label() + " requer " + technology.prerequisite().label() + ".";
            case "STORAGE" -> "O armazém não comporta o custo desta pesquisa.";
            default -> "Recursos insuficientes.";
        };
    }

    /**
     * Cancels the units of an order that were not recruited yet, refunding part of their cost.
     */
    public static void cancelRecruit(GameVillage village, UUID orderId, Instant now) {
        RecruitOrder order = village.getRecruitOrders().stream()
                .filter(candidate -> candidate.getId().equals(orderId))
                .findFirst()
                .orElseThrow(() -> GameException.notFound("RECRUIT_ORDER_NOT_FOUND", "Recrutamento não encontrado na fila."));

        village.getRecruitOrders().remove(order);
        Resources unrecruited = order.getUnit().cost().times(order.remaining());
        refund(village, new Resources(
                Math.round(unrecruited.wood() * GameFormulas.CANCEL_REFUND_RATE),
                Math.round(unrecruited.stone() * GameFormulas.CANCEL_REFUND_RATE),
                Math.round(unrecruited.iron() * GameFormulas.CANCEL_REFUND_RATE)
        ));
        int coins = order.getCoins() == null ? 0 : order.getCoins();
        if (coins > 0 && order.getAmount() > 0) {
            village.setCoins(village.coinCount() + (int) ((long) coins * order.remaining() / order.getAmount()));
        }

        Instant cursor = now;
        for (RecruitOrder pending : ordersIn(village, order.getQueue())) {
            if (!pending.getStartedAt().isAfter(now)) {
                cursor = pending.getFinishesAt();
                continue;
            }
            pending.setStartedAt(cursor);
            pending.setFinishesAt(cursor.plusMillis(pending.getUnitMillis() * pending.getAmount()));
            cursor = pending.getFinishesAt();
        }
    }

    public static List<RecruitOrder> ordersIn(GameVillage village, QueueType queue) {
        return village.getRecruitOrders().stream()
                .filter(order -> order.getQueue() == queue)
                .sorted(Comparator.comparing(RecruitOrder::getStartedAt))
                .toList();
    }

    /** How many units the village can currently pay and house. */
    public static int maxRecruitable(GameVillage village, UnitType unit) {
        Resources cost = unit.cost();
        long max = Long.MAX_VALUE;
        if (cost.wood() > 0) max = Math.min(max, (long) Math.floor(village.getWood()) / cost.wood());
        if (cost.stone() > 0) max = Math.min(max, (long) Math.floor(village.getStone()) / cost.stone());
        if (cost.iron() > 0) max = Math.min(max, (long) Math.floor(village.getIron()) / cost.iron());
        long freePopulation = populationCapacity(village) - populationUsed(village);
        max = Math.min(max, Math.max(0, freePopulation) / unit.population());
        return (int) Math.max(0, Math.min(max, Integer.MAX_VALUE));
    }

    // ------------------------------------------------------------- helpers

    public static boolean canAfford(GameVillage village, Resources cost) {
        return village.getWood() >= cost.wood()
                && village.getStone() >= cost.stone()
                && village.getIron() >= cost.iron();
    }

    private static boolean exceedsStorage(GameVillage village, Resources cost) {
        long cap = storageCapacity(village);
        return cost.wood() > cap || cost.stone() > cap || cost.iron() > cap;
    }

    public static void pay(GameVillage village, Resources cost) {
        village.setWood(village.getWood() - cost.wood());
        village.setStone(village.getStone() - cost.stone());
        village.setIron(village.getIron() - cost.iron());
    }

    /** Adds resources, never above storage (but never removing what is already there). */
    public static void refund(GameVillage village, Resources amount) {
        long cap = storageCapacity(village);
        village.setWood(Math.max(village.getWood(), Math.min(cap, village.getWood() + amount.wood())));
        village.setStone(Math.max(village.getStone(), Math.min(cap, village.getStone() + amount.stone())));
        village.setIron(Math.max(village.getIron(), Math.min(cap, village.getIron() + amount.iron())));
    }

    private static String buildBlockerMessage(String blocker, BuildingType building) {
        return switch (blocker) {
            case "MAX_LEVEL" -> building.label() + " já está no nível máximo.";
            case "QUEUE_FULL" -> "A fila de construção está cheia.";
            case "REQUIREMENTS" -> "Requisitos de " + building.label() + " não cumpridos.";
            case "POPULATION" -> "População insuficiente. Amplie a Fazenda.";
            case "STORAGE" -> "O Armazém não comporta o custo. Amplie o Armazém.";
            default -> "Recursos insuficientes.";
        };
    }
}
