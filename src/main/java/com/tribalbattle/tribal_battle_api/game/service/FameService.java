package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.FameEntry;
import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.FameFeat;
import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.FamePlayer;
import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.FameTotals;
import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.FameTribe;
import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.FameWinner;
import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.HallOfFameResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribe;
import com.tribalbattle.tribal_battle_api.game.entity.GameTribeMember;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorldFame;
import com.tribalbattle.tribal_battle_api.game.repository.GameConquestRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerFeatRepository.FeatTotals;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeMemberRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameTribeRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository.PlayerScore;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldFameRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;

/** The hall of fame: a snapshot of every world that ended, taken when it ends. */
@Service
@RequiredArgsConstructor
public class FameService {

    private static final int TOP = 5;

    private final GameAccess access;
    private final GameWorldRepository worldRepository;
    private final GameWorldFameRepository fameRepository;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final GameTribeRepository tribeRepository;
    private final GameTribeMemberRepository memberRepository;
    private final GamePlayerFeatRepository featRepository;
    private final GameConquestRepository conquestRepository;
    private final ObjectMapper objectMapper;
    private final SeasonService seasons;

    @Transactional
    public HallOfFameResponse hall(String authorizationHeader) {
        access.requireUser(authorizationHeader);
        return hall();
    }

    /** Every ended world, newest first; open to anyone. */
    @Transactional
    public HallOfFameResponse hall() {
        // Worlds that ended before the hall existed get their snapshot now.
        worldRepository.findAll().stream()
                .filter(GameWorld::isEnded)
                .filter(w -> !fameRepository.existsById(w.getId()))
                .forEach(this::record);
        List<FameEntry> entries = fameRepository.findAllByOrderByEndedAtDesc().stream()
                .map(f -> objectMapper.readValue(f.getPayload(), FameEntry.class))
                .toList();
        return new HallOfFameResponse(entries);
    }

    /** Takes the snapshot of an ended world, once. */
    @Transactional
    public void record(GameWorld world) {
        if (!world.isEnded()) {
            return;
        }
        // A season gives its frames as it ends (once, even if the snapshot was taken before).
        seasons.grant(world);
        if (fameRepository.existsById(world.getId())) {
            return;
        }
        FameEntry entry = snapshot(world);
        fameRepository.save(GameWorldFame.builder()
                .worldId(world.getId())
                .endedAt(world.getEndedAt())
                .payload(objectMapper.writeValueAsString(entry))
                .createdAt(access.now())
                .build());
    }

    private FameEntry snapshot(GameWorld world) {
        UUID worldId = world.getId();
        List<GamePlayer> players = playerRepository.findAllByWorldId(worldId);
        Map<UUID, GamePlayer> byId = players.stream().collect(Collectors.toMap(GamePlayer::getId, Function.identity()));
        Map<UUID, GameTribe> tribes = tribeRepository.findAllByWorldId(worldId).stream()
                .collect(Collectors.toMap(GameTribe::getId, Function.identity()));
        Map<UUID, UUID> tribeOf = memberRepository.findAllByPlayerIdIn(byId.keySet()).stream()
                .filter(m -> tribes.containsKey(m.getTribeId()))
                .collect(Collectors.toMap(GameTribeMember::getPlayerId, GameTribeMember::getTribeId));
        Function<UUID, String> tagOf = id -> {
            GameTribe t = tribes.get(tribeOf.get(id));
            return t == null ? null : t.getTag();
        };
        List<PlayerScore> scores = villageRepository.playerScores(worldId);

        List<FamePlayer> topPlayers = scores.stream()
                .filter(s -> byId.containsKey(s.getPlayerId()))
                .limit(TOP)
                .map(s -> {
                    GamePlayer p = byId.get(s.getPlayerId());
                    return new FamePlayer(p.getName(), tagOf.apply(p.getId()), s.getPoints(), s.getVillages(), TribeService.crestOf(p));
                })
                .toList();

        Map<UUID, long[]> tribeTotals = new HashMap<>();
        for (PlayerScore s : scores) {
            UUID tribeId = tribeOf.get(s.getPlayerId());
            if (tribeId != null) {
                long[] t = tribeTotals.computeIfAbsent(tribeId, k -> new long[3]);
                t[0] += s.getPoints();
                t[1] += s.getVillages();
                t[2]++;
            }
        }
        List<FameTribe> topTribes = tribeTotals.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<UUID, long[]> e) -> e.getValue()[0]).reversed())
                .limit(TOP)
                .map(e -> {
                    GameTribe t = tribes.get(e.getKey());
                    return new FameTribe(t.getTag(), t.getName(), e.getValue()[0], e.getValue()[1], e.getValue()[2],
                            TribeService.tribeCrest(t));
                })
                .toList();

        List<FeatTotals> feats = featRepository.totalsSince(worldId, LocalDate.of(2000, 1, 1));
        GameTribe winnerTribe = world.getWinnerTribeId() == null ? null : tribes.get(world.getWinnerTribeId());
        List<String> winnerMembers = winnerTribe == null ? List.of() : tribeOf.entrySet().stream()
                .filter(e -> e.getValue().equals(winnerTribe.getId()))
                .map(e -> byId.get(e.getKey()).getName())
                .sorted()
                .toList();
        FameWinner winner = world.getWinnerTribeTag() == null ? null
                : new FameWinner(world.getWinnerTribeTag(), world.getWinnerTribeName(),
                        winnerTribe == null ? null : TribeService.tribeCrest(winnerTribe), winnerMembers);

        long days = Math.max(0, Duration.between(world.getCreatedAt(), world.getEndedAt()).toDays());
        FameTotals totals = new FameTotals(players.size(), tribeTotals.size(),
                scores.stream().mapToLong(PlayerScore::getVillages).sum(),
                conquestRepository.countByWorldIdAndConqueredAtGreaterThanEqual(worldId, Instant.EPOCH));
        return new FameEntry(worldId, world.getName(), world.getCreatedAt(), world.getEndedAt(), days, winner,
                topPlayers, topTribes,
                top(feats, FeatTotals::getAttack, byId, tagOf),
                top(feats, FeatTotals::getDefense, byId, tagOf),
                top(feats, FeatTotals::getLoot, byId, tagOf),
                top(feats, FeatTotals::getConquests, byId, tagOf),
                totals, world.getSeasonNumber());
    }

    private static List<FameFeat> top(List<FeatTotals> feats, ToLongFunction<FeatTotals> value,
                                      Map<UUID, GamePlayer> players, Function<UUID, String> tagOf) {
        List<FameFeat> list = new ArrayList<>();
        feats.stream()
                .filter(f -> players.containsKey(f.getPlayerId()) && value.applyAsLong(f) > 0)
                .sorted(Comparator.comparingLong(value).reversed())
                .limit(TOP)
                .forEach(f -> list.add(new FameFeat(players.get(f.getPlayerId()).getName(), tagOf.apply(f.getPlayerId()),
                        value.applyAsLong(f))));
        return list;
    }
}
