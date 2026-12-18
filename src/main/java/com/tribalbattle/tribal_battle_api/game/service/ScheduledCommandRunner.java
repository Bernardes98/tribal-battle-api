package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.CommandResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.SendCommandRequest;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameScheduledCommand;
import com.tribalbattle.tribal_battle_api.game.entity.GameScheduledCommand.Status;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameScheduledCommandRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Sends the scheduled commands that are due, each in its own transaction. */
@Slf4j
@Service
public class ScheduledCommandRunner {

    private static final int BATCH_SIZE = 200;
    /** A send that keeps clashing with other writes is given up after this long. */
    private static final Duration GIVE_UP = Duration.ofMinutes(1);

    private final GameScheduledCommandRepository repository;
    private final GameVillageRepository villageRepository;
    private final GamePlayerRepository playerRepository;
    private final GameWorldRepository worldRepository;
    private final WarService warService;
    private final CommandProcessor commandProcessor;
    private final TransactionTemplate transactions;

    public ScheduledCommandRunner(GameScheduledCommandRepository repository, GameVillageRepository villageRepository,
                                  GamePlayerRepository playerRepository, GameWorldRepository worldRepository,
                                  WarService warService, CommandProcessor commandProcessor,
                                  PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.villageRepository = villageRepository;
        this.playerRepository = playerRepository;
        this.worldRepository = worldRepository;
        this.warService = warService;
        this.commandProcessor = commandProcessor;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** @return how many commands left */
    public int run(Instant now) {
        List<UUID> ids = repository.findIdsDue(now, PageRequest.of(0, BATCH_SIZE));
        if (ids.isEmpty()) {
            return 0;
        }
        // Troops coming home right now should be counted before sending.
        commandProcessor.processDue(now);
        int sent = 0;
        for (UUID id : ids) {
            try {
                Boolean ok = transactions.execute(status -> sendOne(id, now));
                sent += Boolean.TRUE.equals(ok) ? 1 : 0;
            } catch (GameException exception) {
                fail(id, exception.getMessage());
            } catch (RuntimeException exception) {
                log.debug("Scheduled command {} not sent yet", id, exception);
                transactions.executeWithoutResult(status -> repository.findById(id)
                        .filter(s -> s.getStatus() == Status.PENDING && s.getSendAt().plus(GIVE_UP).isBefore(now))
                        .ifPresent(s -> {
                            s.setStatus(Status.FAILED);
                            s.setError("Não foi possível enviar no horário.");
                        }));
            }
        }
        return sent;
    }

    private boolean sendOne(UUID id, Instant now) {
        GameScheduledCommand scheduled = repository.findById(id).orElse(null);
        if (scheduled == null || scheduled.getStatus() != Status.PENDING) {
            return false;
        }
        GameVillage origin = villageRepository.findById(scheduled.getOriginVillageId()).orElse(null);
        if (origin == null || !scheduled.getPlayerId().equals(origin.getPlayerId())) {
            throw GameException.conflict("SCHEDULE_ORIGIN_LOST", "A aldeia de origem não é mais sua.");
        }
        GamePlayer player = playerRepository.findById(scheduled.getPlayerId()).orElseThrow();
        GameWorld world = worldRepository.findById(scheduled.getWorldId()).orElseThrow();
        VillageEngine.synchronize(origin, world.getSpeed(), now);
        Map<String, Integer> units = new LinkedHashMap<>();
        scheduled.getUnits().forEach((unit, amount) -> units.put(unit.name(), amount));
        CommandResponse command = warService.dispatch(new GameAccess.VillageContext(world, player, origin, now),
                new SendCommandRequest(scheduled.getTargetVillageId(), scheduled.getType(), units, scheduled.getTrebuchetTarget()));
        scheduled.setStatus(Status.SENT);
        scheduled.setCommandId(command.id());
        repository.save(scheduled);
        return true;
    }

    private void fail(UUID id, String message) {
        transactions.executeWithoutResult(status -> repository.findById(id).ifPresent(s -> {
            if (s.getStatus() == Status.PENDING) {
                s.setStatus(Status.FAILED);
                s.setError(message == null ? "Falhou." : message.length() > 200 ? message.substring(0, 200) : message);
            }
        }));
    }
}
