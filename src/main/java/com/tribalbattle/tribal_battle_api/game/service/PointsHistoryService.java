package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.PointsDay;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayerPointsDay;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerPointsDayRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository.PlayerScore;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Keeps one row of points per player per day, so profiles can show how a player grew. */
@Service
@RequiredArgsConstructor
public class PointsHistoryService {

    /** Days the profile chart covers, today included. */
    public static final int DAYS = 30;

    private final GameWorldRepository worldRepository;
    private final GameVillageRepository villageRepository;
    private final GamePlayerPointsDayRepository dayRepository;

    public static LocalDate dayOf(Instant instant) {
        return instant.atZone(ZoneOffset.UTC).toLocalDate();
    }

    /** Writes today's points for every player of every running world (the last write of the day wins). */
    @Transactional
    public int snapshot(Instant now) {
        LocalDate today = dayOf(now);
        int written = 0;
        for (GameWorld world : worldRepository.findAll()) {
            if (world.getEndedAt() != null) continue;
            List<PlayerScore> scores = villageRepository.playerScores(world.getId());
            if (scores.isEmpty()) continue;
            Map<UUID, GamePlayerPointsDay> existing = dayRepository
                    .findAllByPlayerIdInAndDay(scores.stream().map(PlayerScore::getPlayerId).toList(), today).stream()
                    .collect(Collectors.toMap(GamePlayerPointsDay::getPlayerId, Function.identity()));
            List<GamePlayerPointsDay> rows = new ArrayList<>();
            for (PlayerScore score : scores) {
                GamePlayerPointsDay row = existing.getOrDefault(score.getPlayerId(),
                        GamePlayerPointsDay.builder().playerId(score.getPlayerId()).day(today).build());
                row.setPoints(score.getPoints().intValue());
                row.setVillages(score.getVillages().intValue());
                rows.add(row);
            }
            dayRepository.saveAll(rows);
            written += rows.size();
        }
        return written;
    }

    /** The last {@link #DAYS} days of a player, oldest first; today always shows the live numbers. */
    @Transactional(readOnly = true)
    public List<PointsDay> history(UUID playerId, Instant now, int livePoints, int liveVillages) {
        LocalDate today = dayOf(now);
        List<PointsDay> days = new ArrayList<>(dayRepository
                .findAllByPlayerIdAndDayGreaterThanEqualOrderByDayAsc(playerId, today.minusDays(DAYS - 1)).stream()
                .filter(d -> d.getDay().isBefore(today))
                .map(d -> new PointsDay(d.getDay(), d.getPoints(), d.getVillages()))
                .toList());
        days.add(new PointsDay(today, livePoints, liveVillages));
        return days;
    }
}
