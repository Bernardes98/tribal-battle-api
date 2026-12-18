package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameBuildTemplate;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameBuildTemplateRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import com.tribalbattle.tribal_battle_api.game.rules.Missions;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Queues the next template steps of villages that follow a build template, one village per transaction. */
@Slf4j
@Service
public class BuildTemplateRunner {

    private static final int BATCH_SIZE = 500;

    private final GameVillageRepository villageRepository;
    private final GameWorldRepository worldRepository;
    private final GameBuildTemplateRepository templateRepository;
    private final TransactionTemplate transactions;
    private final MissionTracker missionTracker;

    public BuildTemplateRunner(GameVillageRepository villageRepository, GameWorldRepository worldRepository,
                               GameBuildTemplateRepository templateRepository, PlatformTransactionManager transactionManager,
                               MissionTracker missionTracker) {
        this.missionTracker = missionTracker;
        this.villageRepository = villageRepository;
        this.worldRepository = worldRepository;
        this.templateRepository = templateRepository;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** @return how many levels were queued in all villages */
    public int run(Instant now) {
        List<UUID> ids = villageRepository.findIdsFollowingTemplates(PageRequest.of(0, BATCH_SIZE));
        int queued = 0;
        for (UUID id : ids) {
            try {
                Integer count = transactions.execute(status -> runOne(id, now));
                queued += count == null ? 0 : count;
            } catch (RuntimeException exception) {
                // Usually a clash with the player's own action; the next run tries again.
                log.debug("Build template skipped for village {}", id, exception);
            }
        }
        return queued;
    }

    private int runOne(UUID villageId, Instant now) {
        GameVillage village = villageRepository.findById(villageId).orElse(null);
        if (village == null || village.getBuildTemplateId() == null || village.getPlayerId() == null) {
            return 0;
        }
        GameBuildTemplate template = templateRepository.findById(village.getBuildTemplateId()).orElse(null);
        if (template == null || !template.getPlayerId().equals(village.getPlayerId())) {
            village.setBuildTemplateId(null);
            return 0;
        }
        GameWorld world = worldRepository.findById(village.getWorldId()).orElseThrow();
        if (world.isEnded()) {
            return 0;
        }
        VillageEngine.synchronize(village, world.getSpeed(), now);
        int queued = BuildTemplatePlanner.fill(village, template.getSteps(), GameService.buildSpeed(world, now), now);
        villageRepository.save(village);
        missionTracker.add(village.getPlayerId(), Missions.Metric.BUILD, queued, now);
        return queued;
    }
}
