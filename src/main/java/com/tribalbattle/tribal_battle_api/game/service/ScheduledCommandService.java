package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.VillageRefResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ScheduledCommandDtos.ScheduleCommandRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ScheduledCommandDtos.ScheduledCommandResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ScheduledCommandDtos.ScheduledCommandsResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameScheduledCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GameScheduledCommand.Status;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameScheduledCommandRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Attacks and supports the server sends later, at the time the player chose. */
@Service
@RequiredArgsConstructor
public class ScheduledCommandService {

    public static final int MAX_PENDING = 50;
    public static final Duration MIN_LEAD = Duration.ofSeconds(10);
    public static final Duration MAX_AHEAD = Duration.ofDays(7);
    private static final int RECENT = 20;

    private final GameAccess access;
    private final GameScheduledCommandRepository repository;
    private final GameVillageRepository villageRepository;
    private final GamePlayerRepository playerRepository;

    @Transactional(readOnly = true)
    public ScheduledCommandsResponse list(String authorizationHeader, UUID worldId) {
        GamePlayer player = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        return response(player, access.requireWorld(worldId));
    }

    @Transactional
    public ScheduledCommandsResponse schedule(String authorizationHeader, UUID villageId, ScheduleCommandRequest request) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GameAccess.requireOpen(context.world());
        GameVillage origin = context.village();
        if (request == null || request.targetVillageId() == null) {
            throw GameException.badRequest("SCHEDULE_TARGET", "Escolha o alvo.");
        }
        String type = request.type() == null ? "" : request.type().trim().toUpperCase(Locale.ROOT);
        if (!type.equals("ATTACK") && !type.equals("SUPPORT")) {
            throw GameException.badRequest("COMMAND_INVALID_TYPE", "Tipo de comando inválido.");
        }
        GameVillage target = villageRepository.findById(request.targetVillageId())
                .filter(v -> v.getWorldId().equals(origin.getWorldId()))
                .orElseThrow(GameAccess::villageNotFound);
        if (target.getId().equals(origin.getId())) {
            throw GameException.badRequest("COMMAND_SAME_VILLAGE", "Escolha outra aldeia como alvo.");
        }
        if (type.equals("SUPPORT") && target.getPlayerId() == null) {
            throw GameException.badRequest("COMMAND_SUPPORT_BARBARIAN", "Não é possível apoiar aldeias bárbaras.");
        }
        if (type.equals("ATTACK") && origin.getPlayerId().equals(target.getPlayerId())) {
            throw GameException.badRequest("COMMAND_OWN_VILLAGE", "Você não pode atacar suas próprias aldeias.");
        }
        Map<UnitType, Integer> units = WarService.parseUnits(request.units() == null ? Map.of() : request.units());
        if (units.isEmpty()) {
            throw GameException.badRequest("COMMAND_NO_UNITS", "Selecione ao menos uma unidade.");
        }
        String trebuchet = null;
        if (request.trebuchetTarget() != null && !request.trebuchetTarget().isBlank()) {
            try {
                trebuchet = BuildingType.valueOf(request.trebuchetTarget().trim().toUpperCase(Locale.ROOT)).name();
            } catch (IllegalArgumentException exception) {
                throw GameException.badRequest("UNKNOWN_BUILDING", "Edifício desconhecido.");
            }
        }
        if ((request.sendAt() == null) == (request.arriveAt() == null)) {
            throw GameException.badRequest("SCHEDULE_TIME", "Informe o horário de saída ou o de chegada.");
        }
        Instant now = context.now();
        Instant sendAt = request.sendAt() != null
                ? request.sendAt()
                : request.arriveAt().minusMillis(WarService.travelMillis(origin, target, units, context.world()));
        if (sendAt.isBefore(now.plus(MIN_LEAD))) {
            throw GameException.badRequest("SCHEDULE_TOO_SOON",
                    "A saída precisa ser pelo menos " + MIN_LEAD.toSeconds() + " s no futuro. Para agora, envie direto.");
        }
        if (sendAt.isAfter(now.plus(MAX_AHEAD))) {
            throw GameException.badRequest("SCHEDULE_TOO_FAR", "Só dá para agendar até 7 dias à frente.");
        }
        if (repository.countByPlayerIdAndStatus(context.player().getId(), Status.PENDING) >= MAX_PENDING) {
            throw GameException.conflict("SCHEDULE_LIMIT", "Limite de " + MAX_PENDING + " envios agendados.");
        }
        repository.save(GameScheduledCommand.builder()
                .worldId(origin.getWorldId())
                .playerId(context.player().getId())
                .originVillageId(origin.getId())
                .targetVillageId(target.getId())
                .type(type)
                .trebuchetTarget(trebuchet)
                .sendAt(sendAt)
                .arriveAt(request.arriveAt())
                .createdAt(now)
                .units(new EnumMap<>(units))
                .build());
        return response(context.player(), context.world());
    }

    @Transactional
    public ScheduledCommandsResponse cancel(String authorizationHeader, UUID worldId, UUID scheduledId) {
        GamePlayer player = access.requirePlayer(access.requireUser(authorizationHeader), worldId);
        GameScheduledCommand scheduled = repository.findById(scheduledId)
                .filter(s -> s.getPlayerId().equals(player.getId()))
                .orElseThrow(() -> GameException.notFound("SCHEDULE_NOT_FOUND", "Envio agendado não encontrado."));
        if (scheduled.getStatus() != Status.PENDING) {
            throw GameException.conflict("SCHEDULE_NOT_PENDING", "Este envio já saiu ou falhou.");
        }
        repository.delete(scheduled);
        repository.flush();
        return response(player, access.requireWorld(worldId));
    }

    private ScheduledCommandsResponse response(GamePlayer player, GameWorld world) {
        List<GameScheduledCommand> pending = repository.findAllByPlayerIdAndStatusOrderBySendAtAsc(player.getId(), Status.PENDING);
        List<GameScheduledCommand> recent = repository.findAllByPlayerIdAndStatusNotOrderBySendAtDesc(
                player.getId(), Status.PENDING, PageRequest.of(0, RECENT));
        List<GameScheduledCommand> all = new ArrayList<>(pending);
        all.addAll(recent);
        Set<UUID> ids = new HashSet<>();
        all.forEach(s -> {
            ids.add(s.getOriginVillageId());
            ids.add(s.getTargetVillageId());
        });
        Map<UUID, GameVillage> villages = villageRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(GameVillage::getId, Function.identity()));
        Map<UUID, String> names = names(villages.values());
        return new ScheduledCommandsResponse(
                pending.stream().map(s -> toResponse(s, villages, names, world)).toList(),
                recent.stream().map(s -> toResponse(s, villages, names, world)).toList(),
                MAX_PENDING, MIN_LEAD.toSeconds(), MAX_AHEAD.toHours());
    }

    private Map<UUID, String> names(Collection<GameVillage> villages) {
        Set<UUID> playerIds = villages.stream().map(GameVillage::getPlayerId).filter(Objects::nonNull).collect(Collectors.toSet());
        return playerRepository.findAllById(playerIds).stream().collect(Collectors.toMap(GamePlayer::getId, GamePlayer::getName));
    }

    private static ScheduledCommandResponse toResponse(GameScheduledCommand s, Map<UUID, GameVillage> villages,
                                                       Map<UUID, String> names, GameWorld world) {
        GameVillage origin = villages.get(s.getOriginVillageId());
        GameVillage target = villages.get(s.getTargetVillageId());
        Instant arrive = s.getArriveAt();
        if (arrive == null && origin != null && target != null) {
            arrive = s.getSendAt().plusMillis(WarService.travelMillis(origin, target, s.getUnits(), world));
        }
        Map<String, Integer> units = new LinkedHashMap<>();
        s.getUnits().forEach((unit, amount) -> units.put(unit.name(), amount));
        return new ScheduledCommandResponse(s.getId(), s.getType(), ref(origin, names), ref(target, names), units,
                s.getSendAt(), arrive, s.getStatus().name(), s.getError(), s.getCreatedAt());
    }

    private static VillageRefResponse ref(GameVillage v, Map<UUID, String> names) {
        return v == null ? null : new VillageRefResponse(v.getId(), v.getName(), v.getX(), v.getY(),
                v.getPlayerId() == null ? null : names.get(v.getPlayerId()));
    }
}
