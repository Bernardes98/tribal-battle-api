package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.auth.service.AuthService;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Authentication, ownership checks and catch-up of world events shared by the game services.
 */
@Component
@RequiredArgsConstructor
public class GameAccess {

    private final AuthService authService;
    private final GameWorldRepository worldRepository;
    private final GamePlayerRepository playerRepository;
    private final GameVillageRepository villageRepository;
    private final CommandProcessor commandProcessor;
    private final Clock gameClock;

    public record VillageContext(GameWorld world, GamePlayer player, GameVillage village, Instant now) {
    }

    public Instant now() {
        return gameClock.instant();
    }

    public AppUser requireUser(String authorizationHeader) {
        return authService.requireUser(authService.requireBearerToken(authorizationHeader));
    }

    public GameWorld requireWorld(UUID worldId) {
        return worldRepository.findById(worldId)
                .orElseThrow(() -> GameException.notFound("WORLD_NOT_FOUND", "Mundo não encontrado."));
    }

    public GamePlayer requirePlayer(AppUser user, UUID worldId) {
        return playerRepository.findByWorldIdAndUserId(worldId, user.getId())
                .orElseThrow(() -> GameException.notFound("WORLD_NOT_JOINED", "Você ainda não entrou neste mundo."));
    }

    /**
     * Resolves arrived commands, then loads an owned village synchronized to now.
     * Must run before anything is read in the calling transaction.
     */
    public VillageContext ownVillage(String authorizationHeader, UUID villageId) {
        AppUser user = requireUser(authorizationHeader);
        Instant now = gameClock.instant();
        commandProcessor.processDue(now);

        GameVillage village = villageRepository.findById(villageId).orElseThrow(GameAccess::villageNotFound);
        if (village.getPlayerId() == null) {
            throw villageNotFound();
        }
        GamePlayer owner = playerRepository.findById(village.getPlayerId()).orElseThrow(GameAccess::villageNotFound);
        if (!owner.getUserId().equals(user.getId())) {
            throw villageNotFound();
        }
        GameWorld world = requireWorld(village.getWorldId());
        VillageEngine.synchronize(village, world.getSpeed(), now);
        return new VillageContext(world, owner, village, now);
    }

    public void catchUp() {
        commandProcessor.processDue(gameClock.instant());
    }

    /** Refuses actions that change the game once the world has ended. */
    public static void requireOpen(GameWorld world) {
        if (world.isEnded()) {
            throw GameException.conflict("WORLD_ENDED", "Este mundo terminou: a tribo ["
                    + world.getWinnerTribeTag() + "] " + world.getWinnerTribeName() + " venceu por domínio.");
        }
    }

    public static GameException villageNotFound() {
        return GameException.notFound("VILLAGE_NOT_FOUND", "Aldeia não encontrada.");
    }
}
