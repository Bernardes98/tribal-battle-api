package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.WeeklyAwardDtos.AwardResponse;
import com.tribalbattle.tribal_battle_api.game.dto.WeeklyAwardDtos.TrophyResponse;
import com.tribalbattle.tribal_battle_api.game.dto.WeeklyAwardDtos.WeeklyAwardsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.WeeklyAwardDtos.WinnerResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerFeat;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWeeklyAward;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWeeklyAwardRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.rules.WeeklyAwards;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

/**
 * Hands out the prizes of each finished week's feat rankings and lets the winners claim them.
 * A week is handed out once per world: the podium is written in one transaction, and the unique
 * key on (world, week, category, place) stops a second instance from writing it again.
 */
@Slf4j
@Service
public class WeeklyAwardService {

    private final GameAccess access;
    private final GameWorldRepository worldRepository;
    private final GamePlayerRepository playerRepository;
    private final GamePlayerFeatRepository featRepository;
    private final GameVillageRepository villageRepository;
    private final GameWeeklyAwardRepository awardRepository;
    private final TransactionTemplate newTransaction;

    public WeeklyAwardService(GameAccess access, GameWorldRepository worldRepository, GamePlayerRepository playerRepository,
                              GamePlayerFeatRepository featRepository, GameVillageRepository villageRepository,
                              GameWeeklyAwardRepository awardRepository, PlatformTransactionManager transactionManager) {
        this.access = access;
        this.worldRepository = worldRepository;
        this.playerRepository = playerRepository;
        this.featRepository = featRepository;
        this.villageRepository = villageRepository;
        this.awardRepository = awardRepository;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Hands out last week's prizes in every world that has not had them yet. @return places awarded */
    public int run(Instant now) {
        LocalDate lastWeek = FeatRecorder.weekOf(now).minusWeeks(1);
        int awarded = 0;
        for (GameWorld world : worldRepository.findAllByOrderByCreatedAtAsc()) {
            try {
                Integer count = newTransaction.execute(status -> awardWeek(world.getId(), lastWeek, now));
                awarded += count == null ? 0 : count;
            } catch (DataIntegrityViolationException exception) {
                log.debug("Week {} of world {} already handed out", lastWeek, world.getId(), exception);
            }
        }
        return awarded;
    }

    private int awardWeek(UUID worldId, LocalDate week, Instant now) {
        if (awardRepository.existsByWorldIdAndWeekStart(worldId, week)) {
            return 0;
        }
        List<GamePlayerFeat> feats = featRepository.findAllByWorldIdAndWeekStart(worldId, week);
        if (feats.isEmpty()) {
            return 0;
        }
        java.util.Set<UUID> alive = playerRepository.findAllById(feats.stream().map(GamePlayerFeat::getPlayerId).toList())
                .stream().map(GamePlayer::getId).collect(Collectors.toSet());
        List<GameWeeklyAward> rows = new ArrayList<>();
        for (String category : WeeklyAwards.CATEGORIES) {
            ToLongFunction<GamePlayerFeat> value = metric(category);
            List<GamePlayerFeat> podium = feats.stream()
                    .filter(f -> alive.contains(f.getPlayerId()) && value.applyAsLong(f) > 0)
                    // Ties go to whoever got there first in the week's records: stable either way.
                    .sorted(Comparator.comparingLong(value).reversed().thenComparing(f -> f.getPlayerId().toString()))
                    .limit(WeeklyAwards.PODIUM)
                    .toList();
            for (int i = 0; i < podium.size(); i++) {
                long prize = WeeklyAwards.prize(i + 1);
                rows.add(GameWeeklyAward.builder()
                        .worldId(worldId)
                        .playerId(podium.get(i).getPlayerId())
                        .weekStart(week)
                        .category(category)
                        .place(i + 1)
                        .score(value.applyAsLong(podium.get(i)))
                        .wood(prize).stone(prize).iron(prize)
                        .createdAt(now)
                        .build());
            }
        }
        awardRepository.saveAllAndFlush(rows);
        return rows.size();
    }

    private static ToLongFunction<GamePlayerFeat> metric(String category) {
        return switch (category) {
            case "ATTACK" -> f -> nz(f.getAttack());
            case "DEFENSE" -> f -> nz(f.getDefense());
            case "LOOT" -> f -> nz(f.getLoot());
            default -> f -> f.getConquests() == null ? 0 : f.getConquests();
        };
    }

    private static long nz(Long value) {
        return value == null ? 0 : value;
    }

    @Transactional(readOnly = true)
    public WeeklyAwardsResponse awards(String authorizationHeader, UUID worldId) {
        AppUser user = access.requireUser(authorizationHeader);
        GamePlayer me = access.requirePlayer(user, worldId);
        return response(worldId, me.getId(), access.now());
    }

    @Transactional
    public WeeklyAwardsResponse claim(String authorizationHeader, UUID worldId, UUID awardId, UUID villageId) {
        if (villageId == null) {
            throw GameException.badRequest("AWARD_VILLAGE", "Escolha a aldeia que recebe o prêmio.");
        }
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        if (!context.world().getId().equals(worldId)) {
            throw GameAccess.villageNotFound();
        }
        GameAccess.requireOpen(context.world());
        UUID playerId = context.player().getId();
        GameWeeklyAward award = awardRepository.lockOne(awardId)
                .filter(a -> a.getPlayerId().equals(playerId))
                .orElseThrow(() -> GameException.notFound("AWARD_NOT_FOUND", "Prêmio não encontrado."));
        if (award.getClaimedAt() != null) {
            throw GameException.conflict("AWARD_ALREADY_CLAIMED", "Este prêmio já foi resgatado.");
        }
        award.setClaimedAt(context.now());
        GameVillage village = context.village();
        long cap = VillageEngine.storageCapacity(village);
        village.setWood(Math.max(village.getWood(), Math.min(cap, village.getWood() + award.getWood())));
        village.setStone(Math.max(village.getStone(), Math.min(cap, village.getStone() + award.getStone())));
        village.setIron(Math.max(village.getIron(), Math.min(cap, village.getIron() + award.getIron())));
        villageRepository.save(village);
        awardRepository.flush();
        return response(worldId, playerId, context.now());
    }

    /** The player's podium places, newest first, for the profile. */
    @Transactional(readOnly = true)
    public List<TrophyResponse> trophies(UUID playerId) {
        return awardRepository.findAllByPlayerIdOrderByWeekStartDescCategoryAscPlaceAsc(playerId).stream()
                .map(a -> new TrophyResponse(a.getWeekStart(), a.getCategory(), a.getPlace()))
                .toList();
    }

    private WeeklyAwardsResponse response(UUID worldId, UUID playerId, Instant now) {
        List<AwardResponse> pending = awardRepository.findAllByPlayerIdOrderByWeekStartDescCategoryAscPlaceAsc(playerId).stream()
                .filter(a -> a.getClaimedAt() == null && a.getWorldId().equals(worldId))
                .map(WeeklyAwardService::award)
                .toList();
        LocalDate last = awardRepository.lastWeek(worldId).orElse(null);
        List<WinnerResponse> winners = List.of();
        if (last != null) {
            List<GameWeeklyAward> rows = awardRepository.findAllByWorldIdAndWeekStartOrderByCategoryAscPlaceAsc(worldId, last);
            Map<UUID, GamePlayer> players = playerRepository.findAllById(rows.stream().map(GameWeeklyAward::getPlayerId).toList())
                    .stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
            winners = rows.stream()
                    .sorted(Comparator.comparingInt((GameWeeklyAward a) -> WeeklyAwards.CATEGORIES.indexOf(a.getCategory()))
                            .thenComparing(GameWeeklyAward::getPlace))
                    .map(a -> new WinnerResponse(a.getCategory(), a.getPlace(), a.getPlayerId(),
                            players.containsKey(a.getPlayerId()) ? players.get(a.getPlayerId()).getName() : "?",
                            a.getScore(), a.getPlayerId().equals(playerId)))
                    .toList();
        }
        Instant next = FeatRecorder.weekOf(now).plusWeeks(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        List<Long> prizes = java.util.stream.IntStream.rangeClosed(1, WeeklyAwards.PODIUM)
                .mapToObj(place -> WeeklyAwards.prize(place)).toList();
        return new WeeklyAwardsResponse(pending, last, winners, next, prizes);
    }

    private static AwardResponse award(GameWeeklyAward a) {
        return new AwardResponse(a.getId(), a.getWeekStart(), a.getCategory(), a.getPlace(), a.getScore(),
                new ResourceAmounts(a.getWood(), a.getStone(), a.getIron()), a.getClaimedAt());
    }
}
