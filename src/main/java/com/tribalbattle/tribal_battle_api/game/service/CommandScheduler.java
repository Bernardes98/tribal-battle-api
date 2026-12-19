package com.tribalbattle.tribal_battle_api.game.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;

/**
 * Resolves arrived commands even when nobody is looking at the affected villages,
 * so reports appear on time.
 */
@Slf4j
@Configuration
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.game.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class CommandScheduler {

    private final CommandProcessor processor;
    private final VillageSettler settler;
    private final Clock gameClock;
    private final DominationService domination;
    private final PointsHistoryService pointsHistory;
    private final BuildTemplateRunner buildTemplates;
    private final TradeRouteRunner tradeRoutes;
    private final WeeklyAwardService weeklyAwards;
    private final com.tribalbattle.tribal_battle_api.push.QueueWatcher queueWatcher;

    @Scheduled(fixedDelayString = "${app.game.scheduler.delay-ms:1000}")
    public void tick() {
        try {
            processor.processDue(gameClock.instant());
        } catch (RuntimeException exception) {
            log.warn("Command processing failed; will retry on next tick", exception);
        }
    }

    /** Plans the "construction ready" and "recruitment ready" notifications. */
    @Scheduled(fixedDelayString = "${app.game.scheduler.queue-push-delay-ms:30000}", initialDelayString = "${app.game.scheduler.queue-push-initial-delay-ms:5000}")
    public void queuePush() {
        try {
            queueWatcher.scan(gameClock.instant(), com.tribalbattle.tribal_battle_api.push.QueueWatcher.LOOKAHEAD);
        } catch (RuntimeException exception) {
            log.debug("Queue notifications skipped", exception);
        }
    }

    @Scheduled(fixedDelayString = "${app.game.scheduler.domination-delay-ms:60000}")
    public void domination() {
        try {
            domination.evaluateAll();
        } catch (RuntimeException exception) {
            log.debug("Domination check skipped", exception);
        }
    }

    @Scheduled(fixedDelayString = "${app.game.scheduler.settle-delay-ms:15000}")
    public void settle() {
        try {
            settler.settle(gameClock.instant());
        } catch (RuntimeException exception) {
            // Usually an optimistic-lock clash with a player action; the next run picks it up.
            log.debug("Village settling skipped", exception);
        }
    }

    @Scheduled(fixedDelayString = "${app.game.scheduler.history-delay-ms:600000}", initialDelayString = "${app.game.scheduler.history-initial-delay-ms:30000}")
    public void pointsHistory() {
        try {
            pointsHistory.snapshot(gameClock.instant());
        } catch (RuntimeException exception) {
            log.debug("Points history snapshot skipped", exception);
        }
    }

    @Scheduled(fixedDelayString = "${app.game.scheduler.template-delay-ms:20000}", initialDelayString = "${app.game.scheduler.template-initial-delay-ms:10000}")
    public void buildTemplates() {
        try {
            buildTemplates.run(gameClock.instant());
        } catch (RuntimeException exception) {
            log.debug("Build templates skipped", exception);
        }
    }

    @Scheduled(fixedDelayString = "${app.game.scheduler.trade-route-delay-ms:30000}", initialDelayString = "${app.game.scheduler.trade-route-initial-delay-ms:15000}")
    public void tradeRoutes() {
        try {
            tradeRoutes.run(gameClock.instant());
        } catch (RuntimeException exception) {
            log.debug("Trade routes skipped", exception);
        }
    }

    @Scheduled(fixedDelayString = "${app.game.scheduler.weekly-award-delay-ms:300000}", initialDelayString = "${app.game.scheduler.weekly-award-initial-delay-ms:20000}")
    public void weeklyAwards() {
        try {
            weeklyAwards.run(gameClock.instant());
        } catch (RuntimeException exception) {
            log.debug("Weekly awards skipped", exception);
        }
    }
}
