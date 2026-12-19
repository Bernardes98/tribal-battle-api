package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.AccountSeasonsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.FramesRequest;
import com.tribalbattle.tribal_battle_api.game.dto.SeasonDtos.SeasonResponse;
import com.tribalbattle.tribal_battle_api.game.service.SeasonService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Seasons: the classification of a season world and the frames an account won. */
@RestController
@RequiredArgsConstructor
public class SeasonController {

    private final SeasonService service;

    @GetMapping("/api/v1/game/worlds/{worldId}/season")
    public SeasonResponse season(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                 @PathVariable UUID worldId) {
        return service.season(authorization, worldId);
    }

    @GetMapping("/api/v1/account/seasons")
    public AccountSeasonsResponse account(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return service.account(authorization);
    }

    @PutMapping("/api/v1/account/frames")
    public AccountSeasonsResponse frames(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                         @RequestBody(required = false) FramesRequest request) {
        return service.chooseFrames(authorization, request);
    }
}
