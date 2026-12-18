package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameBuildTemplate.Step;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;

import java.time.Instant;
import java.util.List;

/** Follows a build template: the first step not reached yet is the next one, in order. */
public final class BuildTemplatePlanner {

    private BuildTemplatePlanner() {
    }

    /** First step whose level the village has not reached (queue included), or null when the template is done. */
    public static Step nextStep(GameVillage village, List<Step> steps) {
        for (Step step : steps) {
            int target = Math.min(step.getLevel(), step.getBuilding().maxLevel());
            if (VillageEngine.queuedLevel(village, step.getBuilding()) < target) {
                return step;
            }
        }
        return null;
    }

    /** Why the next step cannot be queued now (QUEUE_FULL, RESOURCES, …), or null when it can or the template is done. */
    public static String blocker(GameVillage village, List<Step> steps) {
        Step next = nextStep(village, steps);
        return next == null ? null : VillageEngine.upgradeBlocker(village, next.getBuilding());
    }

    /**
     * Queues as many next steps as the queue, resources and rules allow. Stops at the first step that
     * cannot be queued, so the order of the template is kept.
     *
     * @return how many levels were queued
     */
    public static int fill(GameVillage village, List<Step> steps, double buildSpeed, Instant now) {
        int queued = 0;
        while (true) {
            Step next = nextStep(village, steps);
            if (next == null || VillageEngine.upgradeBlocker(village, next.getBuilding()) != null) {
                return queued;
            }
            VillageEngine.enqueueBuild(village, next.getBuilding(), buildSpeed, now);
            queued++;
        }
    }
}
