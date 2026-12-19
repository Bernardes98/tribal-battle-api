package com.tribalbattle.tribal_battle_api.push;

import com.tribalbattle.tribal_battle_api.game.entity.BuildOrder;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.RecruitOrder;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.UnitType;
import jakarta.annotation.PreDestroy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * Tells players when a construction or a recruitment finishes. Finished orders are applied
 * lazily (when someone opens the village), so this looks a little ahead, plans a message for
 * the exact second, and checks again at that moment that the order really finished.
 */
@Slf4j
@Component
public class QueueWatcher {

    public static final Duration LOOKAHEAD = Duration.ofSeconds(90);

    enum Kind { BUILD, RECRUIT }

    record Pending(UUID orderId, Kind kind, UUID villageId, UUID playerId, Instant fireAt, String what, ScheduledFuture<?> future) {
    }

    @PersistenceContext
    private EntityManager entityManager;

    private final PushService push;
    private final Clock clock;
    private final TransactionTemplate transaction;
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();

    public QueueWatcher(PushService push, Clock gameClock, PlatformTransactionManager transactionManager) {
        this.push = push;
        this.clock = gameClock;
        this.transaction = new TransactionTemplate(transactionManager);
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("queue-push-");
        scheduler.setDaemon(true);
        scheduler.initialize();
    }

    @PreDestroy
    void stop() {
        scheduler.shutdown();
    }

    /** Plans a message for every player order that finishes within {@code lookahead}. */
    public int scan(Instant now, Duration lookahead) {
        Instant to = now.plus(lookahead);
        List<Object[]> builds = transaction.execute(status -> entityManager.createQuery(
                        "select o.id, o.village.id, o.village.playerId, o.finishesAt, o.building, o.targetLevel from BuildOrder o "
                                + "where o.finishesAt > :from and o.finishesAt <= :to and o.village.playerId is not null", Object[].class)
                .setParameter("from", now).setParameter("to", to).getResultList());
        List<Object[]> recruits = transaction.execute(status -> entityManager.createQuery(
                        "select o.id, o.village.id, o.village.playerId, o.finishesAt, o.unit, o.amount from RecruitOrder o "
                                + "where o.finishesAt > :from and o.finishesAt <= :to and o.village.playerId is not null", Object[].class)
                .setParameter("from", now).setParameter("to", to).getResultList());
        builds.forEach(row -> plan(Kind.BUILD, row));
        recruits.forEach(row -> plan(Kind.RECRUIT, row));
        return builds.size() + recruits.size();
    }

    private void plan(Kind kind, Object[] row) {
        UUID orderId = (UUID) row[0];
        Instant fireAt = (Instant) row[3];
        Pending existing = pending.get(orderId);
        if (existing != null && existing.fireAt().equals(fireAt)) {
            return;
        }
        if (existing != null && existing.future() != null) {
            existing.future().cancel(false);
        }
        String what = kind == Kind.BUILD
                ? ((BuildingType) row[4]).label() + " nível " + row[5]
                : row[5] + " × " + ((UnitType) row[4]).label();
        long delay = Math.max(0, Duration.between(clock.instant(), fireAt).toMillis());
        ScheduledFuture<?> future = scheduler.schedule(() -> fire(orderId), Instant.now().plusMillis(delay + 500));
        pending.put(orderId, new Pending(orderId, kind, (UUID) row[1], (UUID) row[2], fireAt, what, future));
    }

    /** A queue changed by hand (cancelled order): forget its plans, the next scan makes new ones. */
    public void forgetVillage(UUID villageId) {
        pending.values().removeIf(p -> {
            if (p.villageId().equals(villageId)) {
                if (p.future() != null) {
                    p.future().cancel(false);
                }
                return true;
            }
            return false;
        });
    }

    /** Sends every planned message that is due now. The tests use it instead of waiting. */
    public int deliverDue(Instant now) {
        int sent = 0;
        for (Pending p : List.copyOf(pending.values())) {
            if (!p.fireAt().isAfter(now) && fire(p.orderId())) {
                sent++;
            }
        }
        return sent;
    }

    private boolean fire(UUID orderId) {
        Pending p = pending.remove(orderId);
        if (p == null) {
            return false;
        }
        try {
            Boolean sent = transaction.execute(status -> check(p));
            return Boolean.TRUE.equals(sent);
        } catch (RuntimeException exception) {
            log.debug("Queue notification skipped", exception);
            return false;
        }
    }

    private boolean check(Pending p) {
        Instant now = clock.instant();
        GameVillage village = entityManager.find(GameVillage.class, p.villageId());
        if (village == null || !p.playerId().equals(village.getPlayerId())) {
            return false; // conquered meanwhile
        }
        GamePlayer player = entityManager.find(GamePlayer.class, p.playerId());
        if (player == null) {
            return false;
        }
        // Still queued but pushed back (an earlier order was cancelled or sped up): plan again.
        Instant finishesAt = p.kind() == Kind.BUILD
                ? java.util.Optional.ofNullable(entityManager.find(BuildOrder.class, p.orderId())).map(BuildOrder::getFinishesAt).orElse(null)
                : java.util.Optional.ofNullable(entityManager.find(RecruitOrder.class, p.orderId())).map(RecruitOrder::getFinishesAt).orElse(null);
        if (finishesAt != null && finishesAt.isAfter(now.plusSeconds(1))) {
            return replan(p, finishesAt);
        }
        // Due, or gone because it was applied already. Cancelled orders never get here: see forgetVillage.
        boolean build = p.kind() == Kind.BUILD;
        push.notify(player.getUserId(), build ? PushKind.BUILD : PushKind.RECRUIT,
                build ? "Construção pronta" : "Recrutamento pronto",
                p.what() + " em " + village.getName() + ".",
                "/aldeia/" + village.getId());
        return true;
    }

    private boolean replan(Pending p, Instant fireAt) {
        Pending again = new Pending(p.orderId(), p.kind(), p.villageId(), p.playerId(), fireAt, p.what(), null);
        long delay = Math.max(0, Duration.between(clock.instant(), fireAt).toMillis());
        ScheduledFuture<?> future = scheduler.schedule(() -> fire(p.orderId()), Instant.now().plusMillis(delay + 500));
        pending.put(p.orderId(), new Pending(again.orderId(), again.kind(), again.villageId(), again.playerId(), fireAt, again.what(), future));
        return false;
    }
}
