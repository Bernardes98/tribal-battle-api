package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.TribeSkillDtos.DonationRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeSkillDtos.TribeSkillsResponse;
import com.tribalbattle.tribal_battle_api.game.service.TribeSkillService;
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
@RequestMapping("/api/v1/game/tribes/{tribeId}")
@RequiredArgsConstructor
@Tag(name = "Tribe skills", description = "Tribe treasury, donations and skills that help every member.")
public class TribeSkillController {

    private final TribeSkillService service;

    @GetMapping("/skills")
    @Operation(summary = "Treasury, skill levels and donors of my tribe")
    public TribeSkillsResponse skills(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        return service.skills(authorization, tribeId);
    }

    @PostMapping("/donations")
    @Operation(summary = "Give resources from one of my villages to the tribe treasury")
    public TribeSkillsResponse donate(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody DonationRequest request
    ) {
        return service.donate(authorization, tribeId, request);
    }

    @PostMapping("/skills/{skill}/upgrade")
    @Operation(summary = "Spend the treasury on the next level of a skill (leaders only)")
    public TribeSkillsResponse upgrade(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @PathVariable String skill
    ) {
        return service.upgrade(authorization, tribeId, skill);
    }
}
