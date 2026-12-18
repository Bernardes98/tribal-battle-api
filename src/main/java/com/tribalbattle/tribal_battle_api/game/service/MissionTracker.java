package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameMissionProgress;
import com.tribalbattle.tribal_battle_api.game.repository.GameMissionProgressRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import com.tribalbattle.tribal_battle_api.game.rules.Missions.Metric;
import com.tribalbattle.tribal_battle_api.game.rules.Missions.Period;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Counts what players do towards the missions on offer. Increments are single UPDATE statements, so
 * two requests at once never lose a count; the row is created in its own transaction the first time.
 */
@Slf4j
@Component
public class MissionTracker {

    private final GameMissionProgressRepository repository;
    private final TransactionTemplate newTransaction;

    public MissionTracker(GameMissionProgressRepository repository, PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional
    public void add(UUID playerId, Metric metric, long amount, Instant at) {
        if (playerId == null || amount <= 0) {
            return;
        }
        for (Period period : Period.values()) {
            LocalDate start = period.start(at);
            if (Missions.find(period, start, metric) == null) {
                continue;
            }
            if (repository.increment(playerId, period.name(), start, metric.name(), amount) == 0) {
                try {
                    newTransaction.executeWithoutResult(status -> repository.saveAndFlush(GameMissionProgress.builder()
                            .playerId(playerId).period(period.name()).periodStart(start).metric(metric.name()).build()));
                } catch (DataIntegrityViolationException exception) {
                    log.debug("Mission row created by someone else meanwhile", exception);
                }
                repository.increment(playerId, period.name(), start, metric.name(), amount);
            }
        }
    }
}
