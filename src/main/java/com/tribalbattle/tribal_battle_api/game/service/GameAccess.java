package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.auth.service.AuthService;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.entity.GameSitter;
import com.tribalbattle.tribal_battle_api.game.entity.GameVillage;
import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameSitterRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameVillageRepository;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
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
    private final GameSitterRepository sitterRepository;
    private final Clock gameClock;

    /** Header the client sends while playing someone else's account as their sitter. */
    public static final String SIT_HEADER = "X-Sit-As";
    /** Request attribute holding the {@link GameSitter} when this request acts for someone else. */
    public static final String SITTING_ATTRIBUTE = "tb.sitting";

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

    /**
     * The player this request plays in the world: the user's own, or the account they are
     * sitting when the client sends {@link #SIT_HEADER} with that account's player id.
     */
    public GamePlayer requirePlayer(AppUser user, UUID worldId) {
        GamePlayer own = requireOwnPlayer(user, worldId);
        UUID sitAs = sitAsHeader();
        if (sitAs == null || sitAs.equals(own.getId())) {
            return own;
        }
        Optional<GamePlayer> owner = playerRepository.findById(sitAs).filter(p -> p.getWorldId().equals(worldId));
        if (owner.isEmpty()) {
            // The header names an account of another world: it does not apply here.
            return own;
        }
        GameSitter sitting = sitterRepository
                .findFirstByOwnerPlayerIdAndSitterPlayerIdAndEndedAtIsNull(owner.get().getId(), own.getId())
                .orElseThrow(() -> sittingEnded(owner.get()));
        markSitting(sitting);
        return owner.get();
    }

    /** The user's own player, ignoring any sitting. */
    public GamePlayer requireOwnPlayer(AppUser user, UUID worldId) {
        return playerRepository.findByWorldIdAndUserId(worldId, user.getId())
                .orElseThrow(() -> GameException.notFound("WORLD_NOT_JOINED", "Você ainda não entrou neste mundo."));
    }

    /**
     * Whether the user may act for {@code player}: it is theirs, or they are its active sitter.
     * Marks the request as sitting in the second case.
     */
    public boolean actsFor(AppUser user, GamePlayer player) {
        if (player.getUserId().equals(user.getId())) {
            return true;
        }
        Optional<GameSitter> sitting = playerRepository.findByWorldIdAndUserId(player.getWorldId(), user.getId())
                .flatMap(mine -> sitterRepository
                        .findFirstByOwnerPlayerIdAndSitterPlayerIdAndEndedAtIsNull(player.getId(), mine.getId()));
        sitting.ifPresent(this::markSitting);
        return sitting.isPresent();
    }

    /** Refuses account-level decisions (profile, vacation, leaving the tribe…) to a sitter. */
    public void requireNotSitting() {
        if (currentSitting().isPresent()) {
            throw new GameException(HttpStatus.FORBIDDEN, "SITTER_FORBIDDEN",
                    "Como substituto você não pode fazer isso: só o dono da conta pode.");
        }
    }

    /** The sitting this request runs under, if any. */
    public Optional<GameSitter> currentSitting() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return Optional.empty();
        }
        Object value = attributes.getAttribute(SITTING_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        return value instanceof GameSitter sitter ? Optional.of(sitter) : Optional.empty();
    }

    private void markSitting(GameSitter sitting) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            attributes.setAttribute(SITTING_ATTRIBUTE, sitting, RequestAttributes.SCOPE_REQUEST);
        }
    }

    private static UUID sitAsHeader() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes servlet)) {
            return null;
        }
        HttpServletRequest request = servlet.getRequest();
        String value = request.getHeader(SIT_HEADER);
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value.trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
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
        if (!actsFor(user, owner)) {
            if (owner.getId().equals(sitAsHeader())) {
                throw sittingEnded(owner);
            }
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
            throw GameException.conflict("WORLD_ENDED", world.getWinnerTribeTag() == null
                    ? "Este mundo foi encerrado pela administração."
                    : "Este mundo terminou: a tribo [" + world.getWinnerTribeTag() + "] " + world.getWinnerTribeName()
                            + " venceu por domínio.");
        }
    }

    private static GameException sittingEnded(GamePlayer owner) {
        return new GameException(HttpStatus.FORBIDDEN, "SITTING_ENDED", "Você não é mais substituto de " + owner.getName() + ".");
    }

    public static GameException villageNotFound() {
        return GameException.notFound("VILLAGE_NOT_FOUND", "Aldeia não encontrada.");
    }
}
