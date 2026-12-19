package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.FameDtos.HallOfFameResponse;
import com.tribalbattle.tribal_battle_api.game.service.FameService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Hall of fame", description = "Winners and records of the worlds that ended.")
public class FameController {

    private final FameService service;

    @GetMapping("/hall-of-fame")
    @Operation(summary = "Every world that ended, newest first, as it was when it ended")
    public HallOfFameResponse hall(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return service.hall(authorization);
    }
}
