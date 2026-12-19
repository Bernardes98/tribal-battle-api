package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.BuildOrderResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.BuildingDefinition;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.BuildingResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.EffectResponse;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingEffects;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.GameConfigResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.HospitalResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.WoundedResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.NextLevelResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.PlayerResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.PopulationResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ProductionRates;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.TribeBonusResponse;
import com.tribalbattle.tribal_battle_api.game.rules.TribeSkill;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.RecruitOptionResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.RecruitOrderResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.UnitDefinition;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.UnitStockResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageSummary;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.WorldResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.GameFormulas;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import com.tribalbattle.tribal_battle_api.game.rules.WorldEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import com.tribalbattle.tribal_battle_api.game.rules.NightAndMorale;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GameService {

    private static final int PLACEMENT_ATTEMPTS = 200;
    private static final int BARBARIANS_PER_PLAYER = 3;

    private final GameAccess access;
    private final AccountLinks accountLinks;
    private final com.tribalbattle.tribal_battle_api.auth.service.AccountSecurityService accountSecurity;
    private final GameWorldRepository worldRepository;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final EmissaryPricing emissaryPricing;
    private final Clock gameClock;
    private final TribeBonusSync bonusSync;
    private final MissionTracker missionTracker;
    private final com.tribalbattle.tribal_battle_api.push.QueueWatcher queueWatcher;

    /** Beginner protection at speed 1; divided by the world speed. Zero turns it off. */
    @org.springframework.beans.factory.annotation.Value("${app.game.beginner-protection:P3D}")
    private java.time.Duration beginnerProtection;

    // ------------------------------------------------------------ static

    public GameConfigResponse config() {
        List<BuildingDefinition> buildings = Arrays.stream(BuildingType.values())
                .map(building -> new BuildingDefinition(
                        building.name(),
                        building.label(),
                        building.maxLevel(),
                        building.startLevel(),
                        names(building.requirements())
                ))
                .toList();
        List<UnitDefinition> units = Arrays.stream(UnitType.values())
                .map(unit -> new UnitDefinition(
                        unit.name(),
                        unit.label(),
                        unit.queue().name(),
                        unit.building().name(),
                        unit.requiredLevel(),
                        amounts(unit.cost()),
                        unit.population(),
                        unit.attack(),
                        unit.defense(),
                        unit.defenseCavalry(),
                        unit.carry(),
                        unit.minutesPerField(),
                        unit.baseSeconds()
                ))
                .toList();
        return new GameConfigResponse(
                GameFormulas.MAX_BUILD_QUEUE,
                GameFormulas.MAX_RECRUIT_ORDERS_PER_QUEUE,
                buildings,
                units,
                new com.tribalbattle.tribal_battle_api.game.dto.GameDtos.NightRules(
                        NightAndMorale.ZONE.getId(),
                        NightAndMorale.NIGHT_START_HOUR,
                        NightAndMorale.NIGHT_END_HOUR,
                        NightAndMorale.NIGHT_DEFENSE,
                        NightAndMorale.MIN_MORALE)
        );
    }

    // ------------------------------------------------------------ worlds

    @Transactional(readOnly = true)
    public List<WorldResponse> worlds(String authorizationHeader) {
        AppUser user = requireUser(authorizationHeader);
        Set<UUID> joined = playerRepository.findAllByUserId(user.getId()).stream()
                .map(GamePlayer::getWorldId)
                .collect(Collectors.toSet());
        return worldRepository.findAllByOrderByCreatedAtAsc().stream()
                .filter(world -> !world.isPrivateWorld() || joined.contains(world.getId()))
                .map(world -> toWorld(world, joined.contains(world.getId())))
                .toList();
    }

    /** The private world an invitation code opens. */
    @Transactional(readOnly = true)
    public WorldResponse invite(String authorizationHeader, String code) {
        AppUser user = requireUser(authorizationHeader);
        GameWorld world = worldRepository.findByInviteCode(code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT))
                .orElseThrow(() -> GameException.notFound("INVITE_NOT_FOUND", "Este convite não vale mais. Peça um link novo a quem convidou."));
        return toWorld(world, playerRepository.findByWorldIdAndUserId(world.getId(), user.getId()).isPresent());
    }

    @Transactional
    public PlayerResponse join(String authorizationHeader, UUID worldId, String requestedName) {
        return join(authorizationHeader, worldId, requestedName, null);
    }

    @Transactional
    public PlayerResponse join(String authorizationHeader, UUID worldId, String requestedName, String inviteCode) {
        AppUser user = requireUser(authorizationHeader);
        accountSecurity.requireVerifiedEmail(user);
        GameWorld world = requireWorld(worldId);
        GameAccess.requireOpen(world);
        if (world.isPrivateWorld()
                && playerRepository.findByWorldIdAndUserId(worldId, user.getId()).isEmpty()
                && (inviteCode == null || !world.getInviteCode().equalsIgnoreCase(inviteCode.trim()))) {
            throw new GameException(org.springframework.http.HttpStatus.FORBIDDEN, "WORLD_PRIVATE",
                    "Este mundo é privado. Entre pelo link de convite.");
        }

        java.util.Optional<GamePlayer> existing = playerRepository.findByWorldIdAndUserId(worldId, user.getId());
        if (existing.isPresent()) {
            if (villageRepository.countByPlayerId(existing.get().getId()) > 0) {
                throw GameException.conflict("WORLD_ALREADY_JOINED", "Você já joga neste mundo.");
            }
            // Lost every village: start over with a fresh one, keeping name and tribe.
            return settle(world, existing.get());
        }
        accountLinks.requireSingleAccount(user, worldId);

        String name = requestedName == null || requestedName.isBlank()
                ? user.getDisplayName()
                : requestedName.trim();
        if (playerRepository.existsByWorldIdAndNameIgnoreCase(worldId, name)) {
            throw GameException.conflict("PLAYER_NAME_TAKEN", "Já existe um jogador com este nome neste mundo.");
        }

        GamePlayer player = playerRepository.save(GamePlayer.builder()
                .worldId(worldId)
                .userId(user.getId())
                .name(name)
                .build());

        return settle(world, player);
    }

    private PlayerResponse settle(GameWorld world, GamePlayer player) {
        long existingPlayers = playerRepository.countByWorldId(world.getId()) - 1;
        int[] position = findFreePosition(world, existingPlayers);

        GameVillage village = GameVillage.builder()
                .worldId(world.getId())
                .playerId(player.getId())
                .name(defaultVillageName(player.getName()))
                .x(position[0])
                .y(position[1])
                .build();
        VillageEngine.initialize(village, gameClock.instant());
        TribeBonusSync.apply(village, bonusSync.levels(player.getId()));
        villageRepository.save(village);
        spawnBarbarians(world, position[0], position[1]);
        // A world's own setting is in real hours; the server's setting shrinks with world speed.
        long protectionMillis = world.getBeginnerProtectionHours() == null
                ? Math.round(beginnerProtection.toMillis() / world.getSpeed())
                : java.time.Duration.ofHours(world.getBeginnerProtectionHours()).toMillis();
        if (protectionMillis > 0) {
            // Same rule for a fresh start after losing every village.
            player.setProtectedUntil(gameClock.instant().plusMillis(protectionMillis));
            playerRepository.save(player);
        }

        return toPlayer(player);
    }

    @Transactional(readOnly = true)
    public PlayerResponse me(String authorizationHeader, UUID worldId) {
        AppUser user = requireUser(authorizationHeader);
        requireWorld(worldId);
        return toPlayer(access.requirePlayer(user, worldId));
    }

    // ---------------------------------------------------------- villages

    /**
     * Read-only: the synchronization happens in memory and is not written back, so
     * concurrent reads never conflict with each other or with actions.
     */
    @Transactional(readOnly = true)
    public VillageResponse village(String authorizationHeader, UUID villageId) {
        Context context = load(authorizationHeader, villageId);
        return toVillage(context);
    }

    @Transactional
    public VillageResponse rename(String authorizationHeader, UUID villageId, String name) {
        Context context = load(authorizationHeader, villageId);
        context.village().setName(name.trim());
        return save(context);
    }

    @Transactional
    public VillageResponse build(String authorizationHeader, UUID villageId, String building) {
        Context context = load(authorizationHeader, villageId);
        GameAccess.requireOpen(context.world());
        VillageEngine.enqueueBuild(context.village(), parseBuilding(building), buildSpeed(context.world(), context.now()), context.now());
        missionTracker.add(context.village().getPlayerId(), Missions.Metric.BUILD, 1, context.now());
        return save(context);
    }

    @Transactional
    public VillageResponse cancelBuild(String authorizationHeader, UUID villageId, UUID orderId) {
        Context context = load(authorizationHeader, villageId);
        VillageEngine.cancelBuild(context.village(), orderId, context.now());
        queueWatcher.forgetVillage(villageId);
        return save(context);
    }

    @Transactional
    public VillageResponse recruit(String authorizationHeader, UUID villageId, String unit, int amount) {
        Context context = load(authorizationHeader, villageId);
        GameAccess.requireOpen(context.world());
        GameVillage village = context.village();
        UnitType type = parseUnit(unit);
        if (type == UnitType.HERO) {
            if (!context.world().heroOn()) {
                throw GameException.conflict("HERO_DISABLED", "Este mundo é jogado sem Herói.");
            }
            if (amount != 1) {
                throw GameException.badRequest("HERO_ONE", "Convoque um Herói por vez.");
            }
            if (emissaryPricing.owned(village.getPlayerId(), UnitType.HERO) > 0) {
                throw GameException.conflict("HERO_EXISTS", "Você já tem um Herói. Só é possível ter um.");
            }
        }
        int coins = 0;
        if (type == UnitType.EMISSARY && amount > 0) {
            coins = emissaryPricing.standing(village.getPlayerId()).coinsFor(amount);
            if (village.coinCount() < coins) {
                throw GameException.conflict(
                        "RECRUIT_COINS",
                        "Moedas de ouro insuficientes: " + (amount == 1 ? "este Emissário custa " : "estes Emissários custam ")
                                + coins + " moeda(s). Cunhe moedas no Paço Real."
                );
            }
        }
        RecruitOrder order = VillageEngine.enqueueRecruit(village, type, amount, recruitSpeed(context.world(), context.now()), context.now());
        if (coins > 0) {
            village.setCoins(village.coinCount() - coins);
            order.setCoins(coins);
        }
        if (type != UnitType.HERO) {
            missionTracker.add(village.getPlayerId(), Missions.Metric.RECRUIT, amount, context.now());
        }
        return save(context);
    }

    @Transactional
    public VillageResponse cancelRecruit(String authorizationHeader, UUID villageId, UUID orderId) {
        Context context = load(authorizationHeader, villageId);
        VillageEngine.cancelRecruit(context.village(), orderId, context.now());
        queueWatcher.forgetVillage(villageId);
        return save(context);
    }

    // ----------------------------------------------------------- helpers

    private record Context(GameWorld world, GamePlayer player, GameVillage village, Instant now) {
    }

    /** World speed for construction, boosted during the masons' festival. */
    public static double buildSpeed(GameWorld world, Instant now) {
        return world.getSpeed() * com.tribalbattle.tribal_battle_api.game.rules.WorldRules.eventFactor(world, WorldEvent.MASONS_FESTIVAL, now);
    }

    /** World speed for recruitment, boosted while the war drums beat. */
    private static double recruitSpeed(GameWorld world, Instant now) {
        return world.getSpeed() * com.tribalbattle.tribal_battle_api.game.rules.WorldRules.eventFactor(world, WorldEvent.WAR_DRUMS, now);
    }

    private Context load(String authorizationHeader, UUID villageId) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        return new Context(context.world(), context.player(), context.village(), context.now());
    }

    private VillageResponse save(Context context) {
        GameVillage saved = villageRepository.saveAndFlush(context.village());
        return toVillage(new Context(context.world(), context.player(), saved, context.now()));
    }

    private AppUser requireUser(String authorizationHeader) {
        return access.requireUser(authorizationHeader);
    }

    private GameWorld requireWorld(UUID worldId) {
        return access.requireWorld(worldId);
    }

    private BuildingType parseBuilding(String value) {
        try {
            return BuildingType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("UNKNOWN_BUILDING", "Edifício desconhecido.");
        }
    }

    private UnitType parseUnit(String value) {
        try {
            return UnitType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("UNKNOWN_UNIT", "Unidade desconhecida.");
        }
    }

    /**
     * New players settle on a ring around the map center that widens as the world fills up.
     */
    private int[] findFreePosition(GameWorld world, long existingPlayers) {
        int center = world.getSize() / 2;
        double baseRadius = 6 + 2.5 * Math.sqrt(existingPlayers);
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < PLACEMENT_ATTEMPTS; attempt++) {
            double radius = baseRadius + random.nextDouble(0, 4) + attempt / 20.0;
            double angle = random.nextDouble(0, Math.PI * 2);
            int x = clamp(center + (int) Math.round(Math.cos(angle) * radius), world.getSize());
            int y = clamp(center + (int) Math.round(Math.sin(angle) * radius), world.getSize());
            if (!villageRepository.existsByWorldIdAndXAndY(world.getId(), x, y)) {
                return new int[]{x, y};
            }
        }
        throw GameException.conflict("WORLD_FULL", "Não há espaço livre no mapa.");
    }

    /**
     * Each new player brings a few abandoned villages to the neighbourhood, so there is
     * always something to scout and raid.
     */
    private void spawnBarbarians(GameWorld world, int nearX, int nearY) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int created = 0;
        for (int attempt = 0; attempt < 60 && created < BARBARIANS_PER_PLAYER; attempt++) {
            double radius = random.nextDouble(2, 7);
            double angle = random.nextDouble(0, Math.PI * 2);
            int x = clamp(nearX + (int) Math.round(Math.cos(angle) * radius), world.getSize());
            int y = clamp(nearY + (int) Math.round(Math.sin(angle) * radius), world.getSize());
            if (villageRepository.existsByWorldIdAndXAndY(world.getId(), x, y)) {
                continue;
            }
            GameVillage barbarian = GameVillage.builder()
                    .worldId(world.getId())
                    .name("Aldeia bárbara")
                    .x(x)
                    .y(y)
                    .build();
            VillageEngine.initialize(barbarian, gameClock.instant());
            barbarian.getBuildings().put(BuildingType.LUMBER_CAMP, random.nextInt(1, 5));
            barbarian.getBuildings().put(BuildingType.QUARRY, random.nextInt(1, 5));
            barbarian.getBuildings().put(BuildingType.IRON_MINE, random.nextInt(1, 5));
            barbarian.getBuildings().put(BuildingType.WAREHOUSE, 3);
            barbarian.getBuildings().put(BuildingType.PALISADE, random.nextInt(0, 2));
            VillageEngine.refreshPoints(barbarian);
            int lancers = random.nextInt(0, 8);
            if (lancers > 0) {
                barbarian.getUnits().put(UnitType.LANCER, lancers);
            }
            villageRepository.save(barbarian);
            created++;
        }
    }

    private static int clamp(int value, int size) {
        return Math.max(0, Math.min(size - 1, value));
    }

    private static String defaultVillageName(String playerName) {
        String name = "Aldeia de " + playerName;
        return name.length() > 40 ? name.substring(0, 40) : name;
    }

    private WorldResponse toWorld(GameWorld world, boolean joined) {
        return new WorldResponse(
                world.getId(),
                world.getSlug(),
                world.getName(),
                world.getSize(),
                world.getSpeed(),
                world.getUnitSpeed(),
                playerRepository.countByWorldId(world.getId()),
                joined,
                world.getEndedAt(),
                world.getWinnerTribeTag(),
                rulesOf(world, beginnerProtection),
                world.getSeasonNumber(),
                world.getSeasonEndsAt()
        );
    }

    /** The rules of a world, as the pages show them. */
    public static com.tribalbattle.tribal_battle_api.game.dto.GameDtos.WorldRulesResponse rulesOf(GameWorld world, java.time.Duration serverProtection) {
        return new com.tribalbattle.tribal_battle_api.game.dto.GameDtos.WorldRulesResponse(
                world.heroOn(), world.nightOn(), world.moraleOn(), world.eventsOn(),
                world.getBeginnerProtectionHours() == null
                        ? Math.round(serverProtection.toHours() / world.getSpeed())
                        : world.getBeginnerProtectionHours(),
                world.isPrivateWorld());
    }

    private PlayerResponse toPlayer(GamePlayer player) {
        List<VillageSummary> villages = villageRepository.findAllByPlayerIdOrderByCreatedAtAsc(player.getId()).stream()
                .map(village -> new VillageSummary(
                        village.getId(),
                        village.getName(),
                        village.getX(),
                        village.getY(),
                        VillageEngine.points(village)
                ))
                .toList();
        int points = villages.stream().mapToInt(VillageSummary::points).sum();
        return new PlayerResponse(player.getId(), player.getWorldId(), player.getName(), points, villages, player.getTutorialStep());
    }

    private VillageResponse toVillage(Context context) {
        GameVillage village = context.village();
        double speed = buildSpeed(context.world(), context.now());
        double recruitSpeed = recruitSpeed(context.world(), context.now());

        List<BuildingResponse> buildings = Arrays.stream(BuildingType.values())
                .map(building -> {
                    int queued = VillageEngine.queuedLevel(village, building);
                    int nextLevel = queued + 1;
                    NextLevelResponse next = nextLevel > building.maxLevel()
                            ? null
                            : new NextLevelResponse(
                                    nextLevel,
                                    amounts(building.costFor(nextLevel)),
                                    VillageEngine.buildSeconds(village, building, nextLevel, speed),
                                    building.populationAt(nextLevel) - building.populationAt(queued)
                            );
                    return new BuildingResponse(
                            building.name(),
                            building.label(),
                            village.level(building),
                            queued,
                            building.maxLevel(),
                            names(VillageEngine.missingRequirements(village, building)),
                            next,
                            VillageEngine.upgradeBlocker(village, building),
                            BuildingEffects.of(building, village.level(building), nextLevel, context.world().getSpeed()).stream()
                                    .map(e -> new EffectResponse(e.key(), e.label(), e.current(), e.next(), e.unit()))
                                    .toList()
                    );
                })
                .toList();

        List<BuildOrderResponse> buildQueue = village.getBuildOrders().stream()
                .sorted((a, b) -> a.getFinishesAt().compareTo(b.getFinishesAt()))
                .map(order -> new BuildOrderResponse(
                        order.getId(),
                        order.getBuilding().name(),
                        order.getBuilding().label(),
                        order.getTargetLevel(),
                        order.getStartedAt(),
                        order.getFinishesAt()
                ))
                .toList();

        List<UnitStockResponse> units = Arrays.stream(UnitType.values())
                .map(unit -> new UnitStockResponse(unit.name(), unit.label(), village.unitCount(unit)))
                .toList();

        int emissaryCoins = village.getPlayerId() == null
                ? 0
                : emissaryPricing.standing(village.getPlayerId()).coinsFor(1);
        boolean hasHero = village.getPlayerId() != null && emissaryPricing.owned(village.getPlayerId(), UnitType.HERO) > 0;
        List<RecruitOptionResponse> options = Arrays.stream(UnitType.values())
                .map(unit -> {
                    int level = village.level(unit.building());
                    boolean researched = VillageEngine.isResearched(village, unit);
                    boolean available = level >= unit.requiredLevel() && researched;
                    return new RecruitOptionResponse(
                            unit.name(),
                            unit.label(),
                            unit.queue().name(),
                            unit.building().name(),
                            unit.requiredLevel(),
                            available,
                            amounts(unit.cost()),
                            unit.population(),
                            GameFormulas.recruitMillisPerUnit(unit, Math.max(1, level), recruitSpeed),
                            !available ? 0
                                    : unit == UnitType.HERO ? (hasHero || !context.world().heroOn() ? 0 : Math.min(1, VillageEngine.maxRecruitable(village, unit)))
                                    : maxRecruitable(village, unit, emissaryCoins),
                            researched,
                            unit == UnitType.EMISSARY ? emissaryCoins : 0
                    );
                })
                .toList();

        List<RecruitOrderResponse> recruitQueue = village.getRecruitOrders().stream()
                .sorted((a, b) -> a.getStartedAt().compareTo(b.getStartedAt()))
                .map(order -> new RecruitOrderResponse(
                        order.getId(),
                        order.getUnit().name(),
                        order.getUnit().label(),
                        order.getQueue().name(),
                        order.getAmount(),
                        order.getCompleted(),
                        order.getUnitMillis(),
                        order.getStartedAt(),
                        order.getFinishesAt()
                ))
                .toList();

        return new VillageResponse(
                village.getId(),
                village.getWorldId(),
                village.getName(),
                village.getX(),
                village.getY(),
                VillageEngine.points(village),
                context.now(),
                !context.world().isEnded() && context.player().isProtectedAt(context.now()) ? context.player().getProtectedUntil() : null,
                amounts(VillageEngine.stock(village)),
                new ProductionRates(
                        VillageEngine.productionPerHour(village, BuildingType.LUMBER_CAMP, context.world().getSpeed()),
                        VillageEngine.productionPerHour(village, BuildingType.QUARRY, context.world().getSpeed()),
                        VillageEngine.productionPerHour(village, BuildingType.IRON_MINE, context.world().getSpeed())
                ),
                VillageEngine.storageCapacity(village),
                GameFormulas.hiddenCapacity(village.level(BuildingType.HIDEOUT)),
                (int) Math.floor(village.getLoyalty()),
                village.coinCount(),
                PopulationResponse.of(village),
                buildings,
                buildQueue,
                units,
                options,
                recruitQueue,
                new HospitalResponse(
                        village.level(BuildingType.HOSPITAL),
                        VillageEngine.beds(village),
                        VillageEngine.bedsUsed(village),
                        village.getWounded().stream()
                                .map(group -> new WoundedResponse(group.getUnit().name(), group.getUnit().label(),
                                        group.getAmount(), group.getHealsAt()))
                                .toList()),
                new TribeBonusResponse(
                        village.getTribeHarvest(), village.getTribeDefense(), village.getTribeAttack(),
                        TribeSkill.HARVEST.bonus(village.getTribeHarvest()),
                        TribeSkill.DEFENSE.bonus(village.getTribeDefense()),
                        TribeSkill.ATTACK.bonus(village.getTribeAttack()))
        );
    }

    /** Emissaries are also limited by the coins in the village (the price grows with each one). */
    private static int maxRecruitable(GameVillage village, UnitType unit, int nextEmissaryCoins) {
        int max = VillageEngine.maxRecruitable(village, unit);
        if (unit != UnitType.EMISSARY) {
            return max;
        }
        int coins = village.coinCount();
        int affordable = 0;
        int price = nextEmissaryCoins;
        while (affordable < max && coins >= price) {
            coins -= price;
            price++;
            affordable++;
        }
        return affordable;
    }

    private static ResourceAmounts amounts(Resources resources) {
        return new ResourceAmounts(resources.wood(), resources.stone(), resources.iron());
    }

    private static Map<String, Integer> names(Map<BuildingType, Integer> requirements) {
        Map<String, Integer> result = new LinkedHashMap<>();
        requirements.forEach((building, level) -> result.put(building.name(), level));
        return result;
    }
}
