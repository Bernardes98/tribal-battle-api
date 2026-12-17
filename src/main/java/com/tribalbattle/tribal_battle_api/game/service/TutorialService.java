package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.ResourceAmounts;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.TutorialResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.rules.BuildingType;
import com.tribalbattle.tribal_battle_api.game.rules.Resources;
import com.tribalbattle.tribal_battle_api.game.rules.Tutorial;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Keeps the step of the guided tutorial and pays its reward once. */
@Service
@RequiredArgsConstructor
public class TutorialService {

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;

    /** Moves the tutorial forward to {@code step}; going back or standing still changes nothing. */
    @Transactional
    public TutorialResponse advance(String authorizationHeader, UUID villageId, int step) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GamePlayer player = context.player();
        if (step < 0 || step > Tutorial.LAST_STEP) {
            throw GameException.badRequest("TUTORIAL_STEP_INVALID", "Passo do tutorial inválido.");
        }
        if (player.getTutorialStep() >= Tutorial.FINISHED || step <= player.getTutorialStep()) {
            return response(player);
        }
        if (step > Tutorial.UPGRADE_STEP && VillageEngine.queuedLevel(context.village(), BuildingType.LUMBER_CAMP) < 2) {
            throw GameException.conflict("TUTORIAL_UPGRADE_FIRST", "Evolua a Serraria para continuar o tutorial.");
        }
        player.setTutorialStep(step);
        playerRepository.save(player);
        return response(player);
    }

    /** Ends the tutorial on its last step and puts the reward in this village. */
    @Transactional
    public TutorialResponse finish(String authorizationHeader, UUID villageId) {
        GameAccess.VillageContext context = access.ownVillage(authorizationHeader, villageId);
        GamePlayer player = context.player();
        if (player.getTutorialStep() >= Tutorial.FINISHED) {
            throw GameException.conflict("TUTORIAL_FINISHED", "O tutorial já terminou.");
        }
        if (player.getTutorialStep() < Tutorial.LAST_STEP) {
            throw GameException.conflict("TUTORIAL_NOT_DONE", "Conclua os passos do tutorial primeiro.");
        }
        GameVillage village = context.village();
        long cap = VillageEngine.storageCapacity(village);
        Resources reward = Tutorial.REWARD;
        village.setWood(Math.max(village.getWood(), Math.min(cap, village.getWood() + reward.wood())));
        village.setStone(Math.max(village.getStone(), Math.min(cap, village.getStone() + reward.stone())));
        village.setIron(Math.max(village.getIron(), Math.min(cap, village.getIron() + reward.iron())));
        villageRepository.save(village);
        player.setTutorialStep(Tutorial.FINISHED);
        playerRepository.save(player);
        return response(player);
    }

    /** Leaves the tutorial without the reward. */
    @Transactional
    public TutorialResponse skip(String authorizationHeader, UUID villageId) {
        GamePlayer player = access.ownVillage(authorizationHeader, villageId).player();
        if (player.getTutorialStep() < Tutorial.FINISHED) {
            player.setTutorialStep(Tutorial.FINISHED);
            playerRepository.save(player);
        }
        return response(player);
    }

    private static TutorialResponse response(GamePlayer player) {
        Resources r = Tutorial.REWARD;
        return new TutorialResponse(player.getTutorialStep(), player.getTutorialStep() >= Tutorial.FINISHED,
                new ResourceAmounts(r.wood(), r.stone(), r.iron()));
    }
}
