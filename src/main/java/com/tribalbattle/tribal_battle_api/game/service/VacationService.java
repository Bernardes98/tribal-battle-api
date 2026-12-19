package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.dto.VacationDtos.VacationResponse;
import com.tribalbattle.tribal_battle_api.game.entity.GamePlayer;
import com.tribalbattle.tribal_battle_api.game.repository.GamePlayerRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Vacation mode: for a few days nobody can attack the player's villages and the player cannot attack.
 * It starts some hours after booking, so it cannot dodge an attack already in sight, and after it a
 * cooldown has to pass before the next one.
 */
@Service
public class VacationService {

    public static final int MIN_DAYS = 2;
    public static final int MAX_DAYS = 14;

    private final GameAccess access;
    private final GamePlayerRepository playerRepository;
    private final Duration delay;
    private final Duration cooldown;

    public VacationService(
            GameAccess access,
            GamePlayerRepository playerRepository,
            @Value("${app.game.vacation.delay:PT12H}") Duration delay,
            @Value("${app.game.vacation.cooldown:P7D}") Duration cooldown
    ) {
        this.access = access;
        this.playerRepository = playerRepository;
        this.delay = delay;
        this.cooldown = cooldown;
    }

    @Transactional(readOnly = true)
    public VacationResponse state(String authorizationHeader, UUID worldId) {
        GamePlayer player = player(authorizationHeader, worldId);
        return response(player, access.now());
    }

    @Transactional
    public VacationResponse book(String authorizationHeader, UUID worldId, int days) {
        GamePlayer player = player(authorizationHeader, worldId);
        access.requireNotSitting();
        GameAccess.requireOpen(access.requireWorld(worldId));
        Instant now = access.now();
        if (days < MIN_DAYS || days > MAX_DAYS) {
            throw GameException.badRequest("VACATION_DAYS", "Escolha de " + MIN_DAYS + " a " + MAX_DAYS + " dias de férias.");
        }
        String status = status(player, now);
        if (!status.equals("NONE")) {
            throw GameException.conflict("VACATION_ALREADY", "Você já tem férias marcadas.");
        }
        if (player.getVacationAvailableAt() != null && now.isBefore(player.getVacationAvailableAt())) {
            throw GameException.conflict("VACATION_COOLDOWN", "Você só pode marcar novas férias depois do intervalo de descanso.");
        }
        Instant start = now.plus(delay);
        Instant end = start.plus(Duration.ofDays(days));
        player.setVacationStartsAt(start);
        player.setVacationEndsAt(end);
        player.setVacationAvailableAt(end.plus(cooldown));
        playerRepository.save(player);
        return response(player, now);
    }

    /** Cancels booked vacations that have not started, or ends the running one now (the cooldown counts from now). */
    @Transactional
    public VacationResponse end(String authorizationHeader, UUID worldId) {
        GamePlayer player = player(authorizationHeader, worldId);
        access.requireNotSitting();
        Instant now = access.now();
        switch (status(player, now)) {
            case "PENDING" -> {
                player.setVacationStartsAt(null);
                player.setVacationEndsAt(null);
                player.setVacationAvailableAt(null);
            }
            case "ACTIVE" -> {
                player.setVacationEndsAt(now);
                player.setVacationAvailableAt(now.plus(cooldown));
            }
            default -> throw GameException.conflict("VACATION_NONE", "Você não tem férias marcadas.");
        }
        playerRepository.save(player);
        return response(player, now);
    }

    static String status(GamePlayer player, Instant now) {
        if (player.getVacationStartsAt() == null || player.getVacationEndsAt() == null || !now.isBefore(player.getVacationEndsAt())) {
            return "NONE";
        }
        return now.isBefore(player.getVacationStartsAt()) ? "PENDING" : "ACTIVE";
    }

    private VacationResponse response(GamePlayer player, Instant now) {
        String status = status(player, now);
        boolean none = status.equals("NONE");
        Instant available = player.getVacationAvailableAt() != null && now.isBefore(player.getVacationAvailableAt())
                ? player.getVacationAvailableAt() : null;
        return new VacationResponse(
                status,
                none ? null : player.getVacationStartsAt(),
                none ? null : player.getVacationEndsAt(),
                available,
                MIN_DAYS, MAX_DAYS, delay.toMinutes(), (int) cooldown.toDays(), now);
    }

    private GamePlayer player(String authorizationHeader, UUID worldId) {
        return access.requirePlayer(access.requireUser(authorizationHeader), worldId);
    }
}
