package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.MissionDtos.ClaimMissionRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MissionDtos.MissionPeriodResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MissionDtos.MissionResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MissionDtos.MissionsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GameMissionProgress;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GameMissionProgressRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import com.tribalbattle.tribal_battle_api.game.rules.Missions.Metric;
import com.tribalbattle.tribal_battle_api.game.rules.Missions.Mission;
import com.tribalbattle.tribal_battle_api.game.rules.Missions.Period;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Daily and weekly missions: what is on offer, how far the player got, and claiming the rewards. */
@Service
@RequiredArgsConstructor
public class MissionService {

    private final GameAccess access;
    private final GameMissionProgressRepository repository;
    private final GameVillageRepository villageRepository;

    @Transactional(readOnly = true)
    public MissionsResponse missions(String authorizationHeader, UUID worldId) {
        GamePlayer player = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        return response(player.getId(), access.now());
    }

    @Transactional
    public MissionsResponse claim(String authorizationHeader, UUID worldId, ClaimMissionRequest request) {
        if (request == null || request.villageId() == null) {
            throw GameException.badRequest("MISSION_VILLAGE", "Escolha a aldeia que recebe a recompensa.");
        }
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, request.villageId());
        if (!context.world().getId().equals(worldId)) {
            throw GameAccess.villageNotFound();
        }
        GameAccess.requireOpen(context.world());
        Period period = parse(Period.class, request.period());
        Metric metric = parse(Metric.class, request.metric());
        Instant now = context.now();
        LocalDate start = period.start(now);
        Mission mission = Missions.find(period, start, metric);
        if (mission == null) {
            throw GameException.notFound("MISSION_NOT_FOUND", "Esta missão não está disponível agora.");
        }
        UUID playerId = context.player().getId();
        GameMissionProgress progress = repository.lockOne(playerId, period.name(), start, metric.name())
                .orElseThrow(() -> GameException.conflict("MISSION_NOT_DONE", "Missão ainda não concluída."));
        if (progress.isClaimed()) {
            throw GameException.conflict("MISSION_ALREADY_CLAIMED", "Recompensa já resgatada.");
        }
        if (progress.getProgress() < mission.target()) {
            throw GameException.conflict("MISSION_NOT_DONE", "Missão ainda não concluída.");
        }
        progress.setClaimed(true);
        repository.save(progress);

        GameVillage village = context.village();
        long cap = VillageEngine.storageCapacity(village);
        Resources r = mission.reward();
        village.setWood(Math.max(village.getWood(), Math.min(cap, village.getWood() + r.wood())));
        village.setStone(Math.max(village.getStone(), Math.min(cap, village.getStone() + r.stone())));
        village.setIron(Math.max(village.getIron(), Math.min(cap, village.getIron() + r.iron())));
        villageRepository.save(village);
        repository.flush();
        return response(playerId, now);
    }

    private MissionsResponse response(UUID playerId, Instant now) {
        LocalDate day = Period.DAY.start(now);
        LocalDate week = Period.WEEK.start(now);
        Map<String, GameMissionProgress> rows = repository.findAllByPlayerIdAndPeriodStartIn(playerId, List.of(day, week))
                .stream()
                .collect(Collectors.toMap(r -> r.getPeriod() + ":" + r.getPeriodStart() + ":" + r.getMetric(), r -> r, (a, b) -> a));
        MissionPeriodResponse daily = period(Period.DAY, day, rows);
        MissionPeriodResponse weekly = period(Period.WEEK, week, rows);
        int claimable = (int) java.util.stream.Stream.concat(daily.missions().stream(), weekly.missions().stream())
                .filter(m -> m.completed() && !m.claimed())
                .count();
        return new MissionsResponse(daily, weekly, claimable);
    }

    private static MissionPeriodResponse period(Period period, LocalDate start, Map<String, GameMissionProgress> rows) {
        List<MissionResponse> missions = Missions.of(period, start).stream()
                .map(m -> {
                    GameMissionProgress row = rows.get(period.name() + ":" + start + ":" + m.metric().name());
                    long done = row == null ? 0 : row.getProgress();
                    return new MissionResponse(period.name(), m.metric().name(), m.title(), m.target(),
                            Math.min(done, m.target()), done >= m.target(), row != null && row.isClaimed(),
                            new ResourceAmounts(m.reward().wood(), m.reward().stone(), m.reward().iron()));
                })
                .toList();
        return new MissionPeriodResponse(period.name(), start, period.end(start), missions);
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value == null ? "" : value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw GameException.badRequest("MISSION_INVALID", "Missão inválida.");
        }
    }
}
