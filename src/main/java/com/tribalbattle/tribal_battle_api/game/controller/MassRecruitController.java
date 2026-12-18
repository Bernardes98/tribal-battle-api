package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.MassRecruitDtos.MassRecruitRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MassRecruitDtos.MassRecruitResult;
import com.tribalbattle.tribal_battle_api.game.dto.MassRecruitDtos.MassRecruitState;
import com.tribalbattle.tribal_battle_api.game.service.MassRecruitService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/game/worlds/{worldId}/mass-recruit")
@Tag(name = "Mass recruitment", description = "Queue troops in many villages at once.")
public class MassRecruitController {

    private final MassRecruitService service;

    @GetMapping
    @Operation(summary = "Every village of yours with its recruitment options and queues")
    public MassRecruitState state(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.state(authorization, worldId);
    }

    @PostMapping
    @Operation(summary = "Queue many orders; each one succeeds or fails on its own")
    public MassRecruitResult recruit(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody MassRecruitRequest request
    ) {
        return service.recruit(authorization, worldId, request);
    }
}
