package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.SimulatorDtos.SimulateRequest;
import com.tribalbattle.tribal_battle_api.game.dto.SimulatorDtos.SimulationPrefill;
import com.tribalbattle.tribal_battle_api.game.dto.SimulatorDtos.SimulationResponse;
import com.tribalbattle.tribal_battle_api.game.service.SimulatorService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Battle simulator", description = "The real combat rules on troops you type in. Nothing moves.")
public class SimulatorController {

    private final SimulatorService service;

    @PostMapping("/api/v1/game/simulate")
    @Operation(summary = "Simulate a battle with the worst luck, no luck and the best luck")
    public SimulationResponse simulate(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody SimulateRequest request
    ) {
        return service.simulate(authorization, request);
    }

    @GetMapping("/api/v1/game/villages/{villageId}/simulate/prefill")
    @Operation(summary = "Your troops at home and what your latest report says about a target")
    public SimulationPrefill prefill(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @RequestParam UUID target
    ) {
        return service.prefill(authorization, villageId, target);
    }
}
