package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.BattleReport;
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.Loot;
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.ScoutInfo;
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.SupportReport;
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.TransportReport;
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.TroopLine;
import com.tribalbattle.tribal_battle_api.game.dto.ReportPayloads.VillageRef;
import com.tribalbattle.tribal_battle_api.game.entity.GameCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerItem;
import com.tribalbattle.tribal_battle_api.game.entity.FarmResult;
import com.tribalbattle.tribal_battle_api.game.repository.FarmResultRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerItemRepository;
import com.tribalbattle.tribal_battle_api.game.rules.HeroItem;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import com.tribalbattle.tribal_battle_api.game.rules.WorldRules;
import com.tribalbattle.tribal_battle_api.game.entity.GameReport;
import com.tribalbattle.tribal_battle_api.game.entity.GameSupport;
import com.tribalbattle.tribal_battle_api.game.entity.GameTransport;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameCommandRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameReportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSupportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTransportRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.CombatResolver;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import com.tribalbattle.tribal_battle_api.game.rules.CommandType;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.rules.WorldEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.DoubleSupplier;

/**
 * Resolves every command whose arrival time has passed, strictly in arrival order,
 * in its own transaction so the caller sees the results.
 *
 * <p>Single-instance deployment: a JVM lock serializes processing.</p>
 */
@Slf4j
@Service
public class CommandProcessor {

    private static final int BATCH_SIZE = 200;

    private final GameCommandRepository commandRepository;
    private final GameSupportRepository supportRepository;
    private final GameVillageRepository villageRepository;
    private final GameWorldRepository worldRepository;
    private final GamePlayerRepository playerRepository;
    private final GameReportRepository reportRepository;
    private final GameTransportRepository transportRepository;
    private final ObjectMapper objectMapper;
    private final com.tribalbattle.tribal_battle_api.realtime.RealtimeHub realtime;
    private final FeatRecorder featRecorder;
    private final GamePlayerItemRepository itemRepository;
    private final FarmResultRepository farmResultRepository;
    private final TransactionTemplate transactionTemplate;
    private final TribeChatLog tribeChat;
    private final TribeBonusSync bonusSync;
    private final MissionTracker missionTracker;
    private final ConquestRecorder conquestRecorder;
    private final WarScore warScore;
    private final ReentrantLock lock = new ReentrantLock();

    /** Luck source; replaceable in tests. */
    private DoubleSupplier luck = () -> ThreadLocalRandom.current()
            .nextDouble(-CombatResolver.MAX_LUCK, CombatResolver.MAX_LUCK);

    public CommandProcessor(
            GameCommandRepository commandRepository,
            GameSupportRepository supportRepository,
            GameVillageRepository villageRepository,
            GameWorldRepository worldRepository,
            GamePlayerRepository playerRepository,
            GameReportRepository reportRepository,
            GameTransportRepository transportRepository,
            ObjectMapper objectMapper,
            FeatRecorder featRecorder,
            GamePlayerItemRepository itemRepository,
            FarmResultRepository farmResultRepository,
            PlatformTransactionManager transactionManager,
            TribeChatLog tribeChat,
            TribeBonusSync bonusSync,
            MissionTracker missionTracker,
            ConquestRecorder conquestRecorder,
            WarScore warScore,
            com.tribalbattle.tribal_battle_api.realtime.RealtimeHub realtime
    ) {
        this.realtime = realtime;
        this.conquestRecorder = conquestRecorder;
        this.warScore = warScore;
        this.missionTracker = missionTracker;
        this.tribeChat = tribeChat;
        this.bonusSync = bonusSync;
        this.farmResultRepository = farmResultRepository;
        this.featRecorder = featRecorder;
        this.itemRepository = itemRepository;
        this.commandRepository = commandRepository;
        this.supportRepository = supportRepository;
        this.villageRepository = villageRepository;
        this.worldRepository = worldRepository;
        this.playerRepository = playerRepository;
        this.reportRepository = reportRepository;
        this.transportRepository = transportRepository;
        this.objectMapper = objectMapper;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Loyalty removed by one surviving emissary; replaceable in tests. */
    private java.util.function.IntSupplier emissaryDrop = () -> ThreadLocalRandom.current()
            .nextInt(GameFormulas.EMISSARY_MIN_DROP, GameFormulas.EMISSARY_MAX_DROP + 1);

    /** Roll for finding an item after a won attack; replaceable in tests. */
    private DoubleSupplier itemRoll = () -> ThreadLocalRandom.current().nextDouble();

    public void setItemRoll(DoubleSupplier itemRoll) {
        this.itemRoll = itemRoll;
    }

    public void setLuck(DoubleSupplier luck) {
        this.luck = luck;
    }

    public void setEmissaryDrop(java.util.function.IntSupplier emissaryDrop) {
        this.emissaryDrop = emissaryDrop;
    }

    public void processDue(Instant now) {
        lock.lock();
        try {
            boolean more = true;
            while (more) {
                Boolean full = transactionTemplate.execute(status -> processBatch(now));
                more = Boolean.TRUE.equals(full);
            }
        } finally {
            lock.unlock();
        }
    }

    private boolean processBatch(Instant now) {
        List<GameCommand> due = commandRepository.findByArrivesAtLessThanEqualOrderByArrivesAtAsc(
                now,
                PageRequest.of(0, BATCH_SIZE)
        );
        List<GameTransport> transports = transportRepository.findByArrivesAtLessThanEqualOrderByArrivesAtAsc(
                now,
                PageRequest.of(0, BATCH_SIZE)
        );
        // Merge both queues so everything happens in arrival order (merchants may arrive before a raid).
        List<Object> events = new java.util.ArrayList<>(due.size() + transports.size());
        events.addAll(due);
        events.addAll(transports);
        events.sort(java.util.Comparator.comparing(CommandProcessor::arrivalOf));

        Map<UUID, GameWorld> worlds = new HashMap<>();
        for (Object event : events) {
            if (event instanceof GameTransport transport) {
                GameWorld world = worlds.computeIfAbsent(transport.getWorldId(), id -> worldRepository.findById(id).orElseThrow());
                resolveTransport(world, transport);
                transportRepository.flush();
                continue;
            }
            GameCommand command = (GameCommand) event;
            GameWorld world = worlds.computeIfAbsent(command.getWorldId(), id -> worldRepository.findById(id).orElseThrow());
            switch (command.getType()) {
                case ATTACK -> resolveAttack(world, command);
                case SUPPORT -> resolveSupport(command);
                case RETURN -> resolveReturn(world, command);
            }
            commandRepository.delete(command);
            commandRepository.flush();
        }
        // Commands created while processing (returns) may already be due as well.
        return !events.isEmpty();
    }

    private static Instant arrivalOf(Object event) {
        return event instanceof GameTransport transport
                ? transport.getArrivesAt()
                : ((GameCommand) event).getArrivesAt();
    }

    // ----------------------------------------------------------- merchants

    private void resolveTransport(GameWorld world, GameTransport transport) {
        if (transport.getStatus() == GameTransport.Status.RETURNING) {
            transportRepository.delete(transport);
            return;
        }
        Instant at = transport.getArrivesAt();
        GameVillage target = villageRepository.findById(transport.getTargetVillageId()).orElseThrow();
        VillageEngine.synchronize(target, world.getSpeed(), at);
        long cap = VillageEngine.storageCapacity(target);
        target.setWood(Math.max(target.getWood(), Math.min(cap, target.getWood() + transport.getWood())));
        target.setStone(Math.max(target.getStone(), Math.min(cap, target.getStone() + transport.getStone())));
        target.setIron(Math.max(target.getIron(), Math.min(cap, target.getIron() + transport.getIron())));
        int coins = transport.getCoins() == null ? 0 : transport.getCoins();
        if (coins > 0) {
            target.setCoins(target.coinCount() + coins);
        }
        villageRepository.save(target);

        GameVillage origin = villageRepository.findById(transport.getOriginVillageId()).orElse(null);
        boolean foreign = target.getPlayerId() != null
                && (origin == null || !target.getPlayerId().equals(origin.getPlayerId()));
        if (foreign && origin != null) {
            report(transport.getWorldId(), target.getPlayerId(),
                    Boolean.TRUE.equals(transport.getTrade()) ? "TRADE_RECEIVED" : "RESOURCES_RECEIVED",
                    (Boolean.TRUE.equals(transport.getTrade()) ? "Troca entregue: " : "Recursos recebidos: ")
                            + origin.getName() + " → " + target.getName(),
                    at,
                    new TransportReport(ref(origin), ref(target), transport.getWood(), transport.getStone(),
                            transport.getIron(), Boolean.TRUE.equals(transport.getTrade())));
        }

        // The merchants walk back empty, taking as long as they took to come.
        long travel = java.time.Duration.between(transport.getSentAt(), at).toMillis();
        transport.setStatus(GameTransport.Status.RETURNING);
        transport.setSentAt(at);
        transport.setArrivesAt(at.plusMillis(travel));
        transportRepository.save(transport);
    }

    // -------------------------------------------------------------- attack

    private void resolveAttack(GameWorld world, GameCommand command) {
        Instant at = command.getArrivesAt();
        VillageRef defenderBefore = ref(villageRepository.findById(command.getTargetVillageId()).orElseThrow());
        GameVillage origin = villageRepository.findById(command.getOriginVillageId()).orElseThrow();
        GameVillage target = villageRepository.findById(command.getTargetVillageId()).orElseThrow();
        VillageEngine.synchronize(target, world.getSpeed(), at);

        List<GameSupport> supports = supportRepository.findAllByHostVillageId(target.getId());
        Map<UnitType, Integer> defenders = new EnumMap<>(UnitType.class);
        target.getUnits().forEach((unit, amount) -> defenders.merge(unit, amount, Integer::sum));
        supports.forEach(support -> support.getUnits().forEach((unit, amount) -> defenders.merge(unit, amount, Integer::sum)));
        Map<UnitType, Integer> defendersBefore = new EnumMap<>(defenders);

        int wallBefore = target.level(BuildingType.PALISADE);
        double luckValue = luck.getAsDouble();
        Map<UnitType, Integer> attackers = command.getUnits();
        // Heroes bring their items into the battle they fight in.
        HeroItem attackerItem = attackers.getOrDefault(UnitType.HERO, 0) > 0 ? heroItemOf(origin.getPlayerId()) : null;
        List<HeroItem> defenderItems = new ArrayList<>();
        if (target.unitCount(UnitType.HERO) > 0) {
            addIfPresent(defenderItems, heroItemOf(target.getPlayerId()));
        }
        for (GameSupport support : supports) {
            if (support.getUnits().getOrDefault(UnitType.HERO, 0) > 0) {
                villageRepository.findById(support.getOriginVillageId())
                        .ifPresent(owner -> addIfPresent(defenderItems, heroItemOf(owner.getPlayerId())));
            }
        }
        Map<UnitType, Double> unitAttack = new EnumMap<>(UnitType.class);
        if (attackerItem != null && attackerItem.attack() > 0) {
            unitAttack.put(attackerItem.unit(), attackerItem.attack());
        }
        Map<UnitType, Double> unitDefense = new EnumMap<>(UnitType.class);
        defenderItems.forEach(item -> {
            if (item.defense() > 0) {
                unitDefense.merge(item.unit(), item.defense(), Math::max);
            }
        });
        double ramFactor = attackerItem != null && attackerItem.unit() == UnitType.RAM ? attackerItem.siege() : 1;
        double trebuchetFactor = attackerItem != null && attackerItem.unit() == UnitType.TREBUCHET ? attackerItem.siege() : 1;
        boolean barbarianTarget = target.getPlayerId() == null;
        double morale = origin.getPlayerId() == null ? 1 : WorldRules.morale(world,
                villageRepository.totalPoints(origin.getPlayerId()),
                barbarianTarget ? 0 : villageRepository.totalPoints(target.getPlayerId()),
                barbarianTarget);
        double nightFactor = WorldRules.nightFactor(world, at, barbarianTarget);
        CombatResolver.Outcome outcome = CombatResolver.resolve(attackers, defenders, wallBefore, luckValue,
                new CombatResolver.Modifiers(VillageEngine.attackBonus(origin), VillageEngine.defenseBonus(target),
                        unitAttack, unitDefense, ramFactor, morale, nightFactor));
        boolean night = nightFactor > 1;

        // Attacker losses
        Map<UnitType, Integer> attackerLost = CombatResolver.losses(attackers, outcome.attackerLossRatio(), outcome.scoutsLost());
        origin.setAwayPopulation(origin.getAwayPopulation() - population(attackerLost));
        Map<UnitType, Integer> survivors = subtract(attackers, attackerLost);
        // Part of the fallen reach their own Healing House wounded.
        Map<UnitType, Integer> attackerWounded = VillageEngine.admitWounded(origin, attackerLost, at, world.getSpeed());
        Map<UnitType, Integer> defenderWounded = new EnumMap<>(UnitType.class);

        // Defender losses, group by group
        Map<UnitType, Integer> defenderLost = new EnumMap<>(UnitType.class);
        if (outcome.battle()) {
            Map<UnitType, Integer> homeLost = CombatResolver.defenderLosses(target.getUnits(), outcome.defenderLossRatio());
            target.setUnits(subtract(target.getUnits(), homeLost));
            homeLost.forEach((unit, amount) -> defenderLost.merge(unit, amount, Integer::sum));
            defenderWounded.putAll(VillageEngine.admitWounded(target, homeLost, at, world.getSpeed()));

            for (GameSupport support : supports) {
                Map<UnitType, Integer> lost = CombatResolver.defenderLosses(support.getUnits(), outcome.defenderLossRatio());
                if (lost.isEmpty()) {
                    continue;
                }
                lost.forEach((unit, amount) -> defenderLost.merge(unit, amount, Integer::sum));
                Map<UnitType, Integer> left = subtract(support.getUnits(), lost);
                GameVillage supportOrigin = villageRepository.findById(support.getOriginVillageId()).orElseThrow();
                supportOrigin.setAwayPopulation(supportOrigin.getAwayPopulation() - population(lost));
                VillageEngine.admitWounded(supportOrigin, lost, at, world.getSpeed());
                if (left.isEmpty()) {
                    supportRepository.delete(support);
                } else {
                    support.getUnits().clear();
                    support.getUnits().putAll(left);
                }
            }
        }

        // Wall and trebuchet damage
        target.getBuildings().put(BuildingType.PALISADE, outcome.wallAfter());
        String damagedBuilding = null;
        int damagedFrom = 0;
        int damagedTo = 0;
        int survivingTrebuchets = (int) Math.round(survivors.getOrDefault(UnitType.TREBUCHET, 0) * trebuchetFactor);
        if (outcome.attackerWon() && outcome.battle() && survivingTrebuchets > 0) {
            BuildingType aim = command.getTrebuchetTarget() == null ? BuildingType.HALL : command.getTrebuchetTarget();
            int level = target.level(aim);
            int minimum = aim == BuildingType.HALL ? 1 : 0;
            int damage = Math.min(level - minimum, CombatResolver.trebuchetDamage(survivingTrebuchets, level));
            if (damage > 0) {
                target.getBuildings().put(aim, level - damage);
                damagedBuilding = aim.name();
                damagedFrom = level;
                damagedTo = level - damage;
            }
        }

        // Loot
        long baseCapacity = survivors.entrySet().stream()
                .mapToLong(entry -> (long) entry.getKey().carry() * entry.getValue())
                .sum();
        long capacity = (long) Math.floor(baseCapacity * WorldRules.eventFactor(world, WorldEvent.LOOT_MOON, at));
        long[] loot = {0, 0, 0};
        if (outcome.battle() && outcome.attackerWon() && capacity > 0) {
            loot = plunder(target, capacity);
        }

        // Emissaries lower loyalty; at zero the village changes hands
        Integer loyaltyBefore = null;
        Integer loyaltyAfter = null;
        boolean conquered = false;
        int survivingEmissaries = survivors.getOrDefault(UnitType.EMISSARY, 0);
        boolean foreign = target.getPlayerId() == null || !target.getPlayerId().equals(origin.getPlayerId());
        if (outcome.battle() && outcome.attackerWon() && survivingEmissaries > 0 && foreign && origin.getPlayerId() != null) {
            double loyalty = target.getLoyalty();
            loyaltyBefore = (int) Math.floor(loyalty);
            for (int i = 0; i < survivingEmissaries; i++) {
                loyalty -= emissaryDrop.getAsInt();
            }
            if (loyalty <= 0) {
                conquered = true;
                conquer(target, origin);
                // One emissary stays to govern the village.
                survivors.merge(UnitType.EMISSARY, -1, Integer::sum);
                survivors.remove(UnitType.EMISSARY, 0);
                origin.setAwayPopulation(origin.getAwayPopulation() - UnitType.EMISSARY.population());
                loyalty = GameFormulas.LOYALTY_AFTER_CONQUEST;
            }
            target.setLoyalty(loyalty);
            loyaltyAfter = (int) Math.floor(loyalty);
        }
        VillageEngine.refreshPoints(target);

        // A hero who wins may find an item.
        HeroItem itemFound = null;
        if (outcome.battle() && outcome.attackerWon() && survivors.getOrDefault(UnitType.HERO, 0) > 0
                && origin.getPlayerId() != null) {
            itemFound = findItem(origin.getPlayerId(), at);
        }

        // Survivors walk home with the loot
        if (!survivors.isEmpty()) {
            double distance = CombatResolver.distance(origin.getX(), origin.getY(), target.getX(), target.getY());
            long travel = Math.round(CombatResolver.travelMillis(survivors, distance, world.getUnitSpeed())
                    * VillageEngine.travelFactor(origin));
            commandRepository.save(GameCommand.builder()
                    .worldId(command.getWorldId())
                    .type(CommandType.RETURN)
                    .originVillageId(origin.getId())
                    .sourceVillageId(target.getId())
                    .targetVillageId(origin.getId())
                    .sentAt(at)
                    .arrivesAt(at.plusMillis(travel))
                    .lootWood(loot[0])
                    .lootStone(loot[1])
                    .lootIron(loot[2])
                    .units(new EnumMap<>(survivors))
                    .build());
        }

        villageRepository.save(target);
        villageRepository.save(origin);

        // Feats for the weekly rankings and the medals
        featRecorder.record(command.getWorldId(), origin.getPlayerId(), at,
                outcome.battle() ? population(defenderLost) : 0, 0, loot[0] + loot[1] + loot[2], conquered ? 1 : 0);
        if (outcome.battle()) {
            featRecorder.record(command.getWorldId(), defenderBefore.playerId(), at, 0, population(attackerLost), 0, 0);
        }
        // Score of a declared war between the two tribes
        warScore.attack(origin.getPlayerId(), defenderBefore.playerId(),
                outcome.battle() ? population(defenderLost) : 0, outcome.battle() ? population(attackerLost) : 0,
                loot[0] + loot[1] + loot[2], conquered);
        // Daily and weekly missions
        if (outcome.battle() && outcome.attackerWon()) {
            missionTracker.add(origin.getPlayerId(), Missions.Metric.WIN, 1, at);
        }
        missionTracker.add(origin.getPlayerId(), Missions.Metric.LOOT, loot[0] + loot[1] + loot[2], at);

        // Reports
        VillageRef attackerRef = ref(origin);
        VillageRef defenderRef = conquered ? defenderBefore : ref(target);
        boolean attackerSawDefenders = survivorsBesides(survivors) || outcome.scoutsSurvived();
        ScoutInfo scouted = outcome.scoutsSurvived()
                ? new ScoutInfo(
                        new ResourceAmounts(
                                (long) Math.floor(target.getWood()),
                                (long) Math.floor(target.getStone()),
                                (long) Math.floor(target.getIron())),
                        names(target.getBuildings()))
                : null;
        Loot lootLine = new Loot(loot[0], loot[1], loot[2], capacity);
        TroopLine attackerLine = new TroopLine(names(attackers), names(attackerLost));
        TroopLine defenderLine = new TroopLine(names(defendersBefore), names(defenderLost));

        boolean scoutOnly = !outcome.battle();
        if (origin.getPlayerId() != null) {
            String kind = conquered ? "CONQUEST" : scoutOnly ? "SCOUT" : outcome.attackerWon() ? "ATTACK_WON" : "ATTACK_LOST";
            report(command.getWorldId(), origin.getPlayerId(), kind,
                    (scoutOnly ? "Espionagem: " : "Ataque: ") + origin.getName() + " → " + target.getName(), at,
                    new BattleReport(attackerRef, defenderRef, outcome.attackerWon(), luckValue, attackerLine,
                            attackerSawDefenders ? defenderLine : null, wallBefore, outcome.wallAfter(),
                            damagedBuilding, damagedFrom, damagedTo, lootLine, scouted,
                            loyaltyBefore, loyaltyAfter, conquered,
                            attackerItem == null ? null : attackerItem.name(),
                            attackerSawDefenders ? itemNames(defenderItems) : List.of(),
                            itemFound == null ? null : itemFound.name(),
                            morale, night,
                            names(attackerWounded),
                            attackerSawDefenders ? names(defenderWounded) : Map.of()));
        }
        if (barbarianTarget && !scoutOnly && !conquered && origin.getPlayerId() != null) {
            recordFarm(origin.getPlayerId(), target.getId(), at, outcome.attackerWon(), !attackerLost.isEmpty(),
                    loot[0] + loot[1] + loot[2], capacity);
        }
        if (conquered) {
            conquestRecorder.record(command.getWorldId(), defenderBefore, target.getPoints() == null ? 0 : target.getPoints(),
                    origin.getPlayerId(), at);
            // The tribes of both sides hear about it in their chat.
            String place = defenderBefore.name() + " (" + defenderBefore.x() + "|" + defenderBefore.y() + ")";
            String winner = attackerRef.playerName();
            tribeChat.systemForPlayer(origin.getPlayerId(), winner + " conquistou " + place
                    + (defenderBefore.playerName() == null ? ", uma aldeia bárbara." : " de " + defenderBefore.playerName() + "."));
            tribeChat.systemForPlayer(defenderBefore.playerId(), defenderBefore.playerName() + " perdeu " + place + " para " + winner + ".");
        }
        UUID defenderPlayer = defenderBefore.playerId();
        if (defenderPlayer != null && (!scoutOnly || outcome.scoutsLost() > 0)) {
            String kind = conquered ? "VILLAGE_LOST" : outcome.attackerWon() && !scoutOnly ? "DEFENSE_LOST" : "DEFENSE_WON";
            report(command.getWorldId(), defenderPlayer, kind,
                    (scoutOnly ? "Batedores avistados: " : "Defesa: ") + target.getName() + " atacada por " + origin.getName(), at,
                    new BattleReport(attackerRef, defenderRef, outcome.attackerWon(), luckValue,
                            // The defender sees what attacked only if some attacker died or the defense held.
                            attackerLost.isEmpty() && outcome.attackerWon() ? null : attackerLine,
                            defenderLine, wallBefore, outcome.wallAfter(),
                            damagedBuilding, damagedFrom, damagedTo, lootLine, null,
                            loyaltyBefore, loyaltyAfter, conquered,
                            attackerLost.isEmpty() && outcome.attackerWon() || attackerItem == null ? null : attackerItem.name(),
                            itemNames(defenderItems),
                            null,
                            morale, night,
                            attackerLost.isEmpty() && outcome.attackerWon() ? Map.of() : names(attackerWounded),
                            names(defenderWounded)));
        }
    }

    private HeroItem heroItemOf(UUID playerId) {
        if (playerId == null) {
            return null;
        }
        return playerRepository.findById(playerId).map(GamePlayer::getHeroItem).orElse(null);
    }

    private static void addIfPresent(List<HeroItem> items, HeroItem item) {
        if (item != null) {
            items.add(item);
        }
    }

    private static List<String> itemNames(List<HeroItem> items) {
        return items.stream().map(Enum::name).toList();
    }

    /** The first win always brings an item; later ones only sometimes. Never a duplicate. */
    private HeroItem findItem(UUID playerId, Instant at) {
        List<GamePlayerItem> owned = itemRepository.findAllByPlayerIdOrderByFoundAtAsc(playerId);
        if (!owned.isEmpty() && itemRoll.getAsDouble() >= HeroItem.FIND_CHANCE) {
            return null;
        }
        java.util.Set<HeroItem> have = owned.stream().map(GamePlayerItem::getItem)
                .collect(java.util.stream.Collectors.toSet());
        List<HeroItem> left = java.util.Arrays.stream(HeroItem.values()).filter(item -> !have.contains(item)).toList();
        if (left.isEmpty()) {
            return null;
        }
        HeroItem item = left.get(ThreadLocalRandom.current().nextInt(left.size()));
        itemRepository.save(GamePlayerItem.builder().playerId(playerId).item(item).foundAt(at).build());
        log.info("Player {} found {}", playerId, item);
        return item;
    }

    /**
     * Hands the village to the attacker. Its queues are lost; its own troops already died in the battle.
     */
    private void conquer(GameVillage target, GameVillage origin) {
        target.setPlayerId(origin.getPlayerId());
        target.setBuildTemplateId(null);
        TribeBonusSync.apply(target, bonusSync.levels(origin.getPlayerId()));
        target.getBuildOrders().clear();
        target.getRecruitOrders().clear();
        target.getWounded().clear();
        if (target.getName().equals("Aldeia bárbara")) {
            target.setName("Aldeia conquistada");
        }
        log.info("Village {} conquered by player {}", target.getId(), origin.getPlayerId());
    }

    private long[] plunder(GameVillage target, long capacity) {
        long hidden = GameFormulas.hiddenCapacity(target.level(BuildingType.HIDEOUT));
        long wood = Math.max(0, (long) Math.floor(target.getWood()) - hidden);
        long stone = Math.max(0, (long) Math.floor(target.getStone()) - hidden);
        long iron = Math.max(0, (long) Math.floor(target.getIron()) - hidden);
        long total = wood + stone + iron;
        if (total > capacity) {
            double share = (double) capacity / total;
            wood = (long) Math.floor(wood * share);
            stone = (long) Math.floor(stone * share);
            iron = (long) Math.floor(iron * share);
        }
        target.setWood(target.getWood() - wood);
        target.setStone(target.getStone() - stone);
        target.setIron(target.getIron() - iron);
        return new long[]{wood, stone, iron};
    }

    // ------------------------------------------------------------- support

    private void resolveSupport(GameCommand command) {
        GameVillage origin = villageRepository.findById(command.getOriginVillageId()).orElseThrow();
        GameVillage host = villageRepository.findById(command.getTargetVillageId()).orElseThrow();
        GameSupport support = supportRepository
                .findByOriginVillageIdAndHostVillageId(origin.getId(), host.getId())
                .orElseGet(() -> GameSupport.builder()
                        .worldId(command.getWorldId())
                        .originVillageId(origin.getId())
                        .hostVillageId(host.getId())
                        .arrivedAt(command.getArrivesAt())
                        .units(new EnumMap<>(UnitType.class))
                        .build());
        command.getUnits().forEach((unit, amount) -> support.getUnits().merge(unit, amount, Integer::sum));
        supportRepository.save(support);

        SupportReport body = new SupportReport(ref(origin), ref(host), names(command.getUnits()));
        if (origin.getPlayerId() != null) {
            report(command.getWorldId(), origin.getPlayerId(), "SUPPORT_ARRIVED",
                    "Apoio chegou em " + host.getName(), command.getArrivesAt(), body);
        }
        if (host.getPlayerId() != null && !host.getPlayerId().equals(origin.getPlayerId())) {
            report(command.getWorldId(), host.getPlayerId(), "SUPPORT_RECEIVED",
                    "Apoio de " + origin.getName() + " chegou", command.getArrivesAt(), body);
        }
    }

    // -------------------------------------------------------------- return

    private void resolveReturn(GameWorld world, GameCommand command) {
        GameVillage home = villageRepository.findById(command.getTargetVillageId()).orElseThrow();
        VillageEngine.synchronize(home, world.getSpeed(), command.getArrivesAt());
        command.getUnits().forEach((unit, amount) -> home.getUnits().merge(unit, amount, Integer::sum));
        home.setAwayPopulation(Math.max(0, home.getAwayPopulation() - population(command.getUnits())));

        long cap = VillageEngine.storageCapacity(home);
        home.setWood(Math.max(home.getWood(), Math.min(cap, home.getWood() + command.getLootWood())));
        home.setStone(Math.max(home.getStone(), Math.min(cap, home.getStone() + command.getLootStone())));
        home.setIron(Math.max(home.getIron(), Math.min(cap, home.getIron() + command.getLootIron())));
        villageRepository.save(home);
    }

    // ------------------------------------------------------------- helpers

    /** Remembers the last attack on a barbarian village for the farm assistant. */
    private void recordFarm(UUID playerId, UUID targetId, Instant at, boolean won, boolean losses, long loot, long capacity) {
        FarmResult result = farmResultRepository.findByPlayerIdAndTargetVillageId(playerId, targetId)
                .orElseGet(() -> FarmResult.builder().playerId(playerId).targetVillageId(targetId).build());
        result.setAttackedAt(at);
        result.setOutcome(!won ? FarmResult.DEFEAT : losses ? FarmResult.LOSSES : FarmResult.CLEAN);
        result.setLoot(loot);
        result.setCapacity(capacity);
        farmResultRepository.save(result);
    }

    private void report(UUID worldId, UUID playerId, String kind, String title, Instant at, Object body) {
        reportRepository.save(GameReport.builder()
                .worldId(worldId)
                .playerId(playerId)
                .kind(kind)
                .title(title.length() > 200 ? title.substring(0, 200) : title)
                .payload(objectMapper.writeValueAsString(body))
                .eventAt(at)
                .build());
        realtime.toPlayer(playerId, "report", java.util.Map.of("kind", kind, "worldId", worldId));
    }

    private VillageRef ref(GameVillage village) {
        String playerName = village.getPlayerId() == null
                ? null
                : playerRepository.findById(village.getPlayerId()).map(GamePlayer::getName).orElse(null);
        return new VillageRef(village.getId(), village.getName(), village.getX(), village.getY(), village.getPlayerId(), playerName);
    }

    static int population(Map<UnitType, Integer> units) {
        return units.entrySet().stream().mapToInt(entry -> entry.getKey().population() * entry.getValue()).sum();
    }

    static Map<UnitType, Integer> subtract(Map<UnitType, Integer> from, Map<UnitType, Integer> minus) {
        Map<UnitType, Integer> result = new EnumMap<>(UnitType.class);
        from.forEach((unit, amount) -> {
            int left = amount - minus.getOrDefault(unit, 0);
            if (left > 0) {
                result.put(unit, left);
            }
        });
        return result;
    }

    private static boolean survivorsBesides(Map<UnitType, Integer> survivors) {
        return survivors.entrySet().stream().anyMatch(entry -> entry.getKey() != UnitType.SCOUT && entry.getValue() > 0);
    }

    private static <K extends Enum<K>> Map<String, Integer> names(Map<K, Integer> map) {
        Map<String, Integer> result = new LinkedHashMap<>();
        map.forEach((key, value) -> result.put(key.name(), value));
        return result;
    }
}
