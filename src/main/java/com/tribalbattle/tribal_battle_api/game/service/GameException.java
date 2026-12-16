package com.tribalbattle.tribal_battle_api.game.service;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/**
 * Rule violation or lookup failure inside the game, with a stable code
 * the frontend can translate.
 */
@Getter
public class GameException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public GameException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static GameException badRequest(String code, String message) {
        return new GameException(HttpStatus.BAD_REQUEST, code, message);
    }

    public static GameException conflict(String code, String message) {
        return new GameException(HttpStatus.CONFLICT, code, message);
    }

    public static GameException notFound(String code, String message) {
        return new GameException(HttpStatus.NOT_FOUND, code, message);
    }
}
