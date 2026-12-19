package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.WorldEndDtos.DominationResponse;
import com.tribalbattle.tribal_battle_api.game.dto.WorldEndDtos.TribeShare;
import com.tribalbattle.tribal_battle_api.game.dto.WorldEndDtos.Winner;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * End of the world by tribe domination: when one tribe holds at least {@code targetShare} of the
 * players' villages (and at least {@code minVillages} of them) for {@code hold} without interruption,
 * it wins and the world closes. Barbarian villages do not count.
 */
@Service
public class DominationService {

    private static final int TOP_TRIBES = 5;

    private final GameWorldRepository worldRepository;
    private final GameVillageRepository villageRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GamePlayerRepository playerRepository;
    private final GameAccess access;
    private final Clock gameClock;
    private final double targetShare;
    private final Duration hold;
    private final int minVillages;
    private final FameService fame;
    private final SeasonService seasons;

    public DominationService(
            GameWorldRepository worldRepository,
            GameVillageRepository villageRepository,
            GameTribeRepository tribeRepository,
            GameTribeMemberRepository memberRepository,
            GamePlayerRepository playerRepository,
            GameAccess access,
            Clock gameClock,
            @Value("${app.game.domination.share:0.6}") double targetShare,
            @Value("${app.game.domination.hold:P7D}") Duration hold,
            @Value("${app.game.domination.min-villages:50}") int minVillages,
            FameService fame,
            SeasonService seasons
    ) {
        this.fame = fame;
        this.seasons = seasons;
        this.worldRepository = worldRepository;
        this.villageRepository = villageRepository;
        this.tribeRepository = tribeRepository;
        this.memberRepository = memberRepository;
        this.playerRepository = playerRepository;
        this.access = access;
        this.gameClock = gameClock;
        this.targetShare = targetShare;
        this.hold = hold;
        this.minVillages = minVillages;
    }

    @Transactional
    public DominationResponse domination(String authorizationHeader, UUID worldId) {
        access.requireUser(authorizationHeader);
        access.catchUp();
        GameWorld world = access.requireWorld(worldId);
        Instant now = gameClock.instant();
        Standing standing = evaluate(world, now);
        return toResponse(world, standing, now);
    }

    /** Checks every open world; called by the scheduler. */
    @Transactional
    public void evaluateAll() {
        Instant now = gameClock.instant();
        worldRepository.findAll().stream().filter(world -> !world.isEnded()).forEach(world -> evaluate(world, now));
    }

    private record Standing(long playerVillages, List<TribeShare> tribes) {
        TribeShare top() {
            return tribes.isEmpty() ? null : tribes.get(0);
        }
    }

    private Standing standing(GameWorld world) {
        long total = villageRepository.countByWorldIdAndPlayerIdIsNotNull(world.getId());
        List<GameVillageRepository.TribeVillages> rows = villageRepository.villagesPerTribe(world.getId());
        Map<UUID, GameTribe> tribes = tribeRepository.findAllById(rows.stream().map(GameVillageRepository.TribeVillages::getTribeId).toList())
                .stream().collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        List<TribeShare> shares = rows.stream()
                .filter(row -> tribes.containsKey(row.getTribeId()))
                .limit(TOP_TRIBES)
                .map(row -> {
                    GameTribe tribe = tribes.get(row.getTribeId());
                    return new TribeShare(tribe.getId(), tribe.getName(), tribe.getTag(), row.getVillages(),
                            total == 0 ? 0 : row.getVillages() / (double) total);
                })
                .toList();
        return new Standing(total, shares);
    }

    private Duration holdFor(GameWorld world) {
        return Duration.ofMillis(Math.round(hold.toMillis() / world.getSpeed()));
    }

    private boolean dominates(TribeShare tribe) {
        return tribe != null && tribe.share() >= targetShare && tribe.villages() >= minVillages;
    }

    Standing evaluate(GameWorld world, Instant now) {
        Standing standing = standing(world);
        if (world.isEnded()) {
            return standing;
        }
        if (seasons.closeIfDue(world, now)) {
            fame.record(world);
            return standing;
        }
        TribeShare top = standing.top();
        if (!dominates(top)) {
            if (world.getDominationTribeId() != null) {
                world.setDominationTribeId(null);
                world.setDominationSince(null);
                worldRepository.save(world);
            }
            return standing;
        }
        if (!top.id().equals(world.getDominationTribeId())) {
            world.setDominationTribeId(top.id());
            world.setDominationSince(now);
        } else if (!now.isBefore(world.getDominationSince().plus(holdFor(world)))) {
            world.setEndedAt(world.getDominationSince().plus(holdFor(world)));
            world.setWinnerTribeId(top.id());
            world.setWinnerTribeName(top.name());
            world.setWinnerTribeTag(top.tag());
            worldRepository.save(world);
            fame.record(world);
            return standing;
        }
        worldRepository.save(world);
        return standing;
    }

    private DominationResponse toResponse(GameWorld world, Standing standing, Instant now) {
        TribeShare leader = null;
        if (world.getDominationTribeId() != null) {
            leader = standing.tribes().stream().filter(t -> t.id().equals(world.getDominationTribeId())).findFirst().orElse(null);
        }
        Instant endsAt = world.getDominationSince() == null ? null : world.getDominationSince().plus(holdFor(world));
        Winner winner = null;
        if (world.isEnded() && world.getWinnerTribeId() != null) {
            List<String> members = memberRepository.findAllByTribeId(world.getWinnerTribeId()).stream()
                    .map(GameTribeMember::getPlayerId)
                    .map(id -> playerRepository.findById(id).map(GamePlayer::getName).orElse(null))
                    .filter(name -> name != null)
                    .sorted()
                    .toList();
            winner = new Winner(world.getWinnerTribeId(), world.getWinnerTribeName(), world.getWinnerTribeTag(), members);
        }
        return new DominationResponse(targetShare, holdFor(world).toMillis(), minVillages, standing.playerVillages(),
                standing.tribes(), leader, world.getDominationSince(), endsAt, world.getEndedAt(), winner, now);
    }
}
