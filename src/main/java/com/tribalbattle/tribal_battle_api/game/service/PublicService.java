package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.repository.AppUserRepository;
import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.FameEntry;
import com.tribalbattle.tribal_battle_api.game.dto.PublicDtos.PublicOverview;
import com.tribalbattle.tribal_battle_api.game.dto.PublicDtos.PublicRanking;
import com.tribalbattle.tribal_battle_api.game.dto.PublicDtos.PublicWinner;
import com.tribalbattle.tribal_battle_api.game.dto.PublicDtos.PublicWorld;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.RankingResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * The data of the public front page. Anyone may ask, so answers are kept for a minute.
 */
@Service
@RequiredArgsConstructor
public class PublicService {

    private static final Duration CACHE_FOR = Duration.ofSeconds(60);

    private final GameWorldRepository worldRepository;
    private final GamePlayerRepository playerRepository;
    private final GameTribeRepository tribeRepository;
    private final AppUserRepository userRepository;
    private final TribeService tribeService;
    private final FameService fameService;
    private final Clock clock;

    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(Instant until, Object value) {
    }

    public PublicOverview overview() {
        return cached("overview", this::buildOverview);
    }

    public PublicRanking ranking(UUID worldId) {
        return cached("ranking:" + worldId, () -> {
            GameWorld world = listedWorlds().stream().filter(w -> w.getId().equals(worldId)).findFirst()
                    .orElseThrow(() -> GameException.notFound("WORLD_NOT_FOUND", "Mundo não encontrado."));
            RankingResponse ranking = tribeService.publicRanking(world.getId());
            return new PublicRanking(world.getId(), world.getName(),
                    ranking.players().stream().limit(50).toList(),
                    ranking.tribes().stream().limit(20).toList());
        });
    }

    private PublicOverview buildOverview() {
        Instant now = clock.instant();
        List<GameWorld> worlds = listedWorlds();
        List<PublicWorld> listed = worlds.stream()
                .map(w -> new PublicWorld(w.getId(), w.getName(), w.getSpeed(), w.getSize(),
                        playerRepository.countByWorldId(w.getId()), tribeRepository.countByWorldId(w.getId()),
                        w.getCreatedAt(), Duration.between(w.getCreatedAt(), w.isEnded() ? w.getEndedAt() : now).toDays(),
                        w.getEndedAt(), w.getWinnerTribeTag()))
                // Open worlds first, the busiest on top; then the ended ones, newest first.
                .sorted(Comparator.comparing((PublicWorld w) -> w.endedAt() != null)
                        .thenComparing(Comparator.comparingLong(PublicWorld::players).reversed()))
                .toList();
        PublicWorld featured = listed.stream().filter(w -> w.endedAt() == null).findFirst().orElse(null);
        RankingResponse ranking = featured == null ? null : tribeService.publicRanking(featured.id());
        long activePlayers = listed.stream().filter(w -> w.endedAt() == null).mapToLong(PublicWorld::players).sum();
        List<PublicWinner> winners = fameService.hall().worlds().stream()
                .filter(entry -> entry.winner() != null)
                .limit(3)
                .map(this::winner)
                .toList();
        return new PublicOverview(
                userRepository.count(),
                activePlayers,
                listed,
                featured == null ? null : featured.id(),
                ranking == null ? List.of() : ranking.players().stream().limit(10).toList(),
                ranking == null ? List.of() : ranking.tribes().stream().limit(5).toList(),
                winners);
    }

    private PublicWinner winner(FameEntry entry) {
        return new PublicWinner(entry.worldName(), entry.endedAt(), entry.days(), entry.winner());
    }

    /** The worlds the public pages show. */
    private List<GameWorld> listedWorlds() {
        return worldRepository.findAllByOrderByCreatedAtAsc().stream().filter(w -> !w.isPrivateWorld()).toList();
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, Supplier<T> build) {
        Instant now = clock.instant();
        Cached hit = cache.get(key);
        if (hit != null && hit.until().isAfter(now)) {
            return (T) hit.value();
        }
        T value = build.get();
        cache.put(key, new Cached(now.plus(CACHE_FOR), value));
        return value;
    }
}
