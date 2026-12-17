package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.CourtResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.MintRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.ResearchResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ResearchDtos.StartResearchRequest;
import com.tribalbattle.tribal_battle_api.game.service.ResearchService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/villages/{villageId}")
@RequiredArgsConstructor
@Tag(name = "Research", description = "Forge research, village research tree and gold coins.")
public class ResearchController {

    private final ResearchService service;

    @GetMapping("/research")
    @Operation(summary = "Every research of the village with costs, requirements and the running ones")
    public ResearchResponse research(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.research(authorization, villageId);
    }

    @PostMapping("/research")
    @Operation(summary = "Start researching the next level of a technology")
    public ResearchResponse start(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody StartResearchRequest request
    ) {
        return service.start(authorization, villageId, request.technology());
    }

    @DeleteMapping("/research/{orderId}")
    @Operation(summary = "Cancel a running research and get its cost back")
    public ResearchResponse cancel(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID orderId
    ) {
        return service.cancel(authorization, villageId, orderId);
    }

    @GetMapping("/court")
    @Operation(summary = "Gold coins of the village and the price of the next emissary")
    public CourtResponse court(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.court(authorization, villageId);
    }

    @PostMapping("/court/mint")
    @Operation(summary = "Melt resources into gold coins at the Royal Court")
    public CourtResponse mint(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody MintRequest request
    ) {
        return service.mint(authorization, villageId, request.amount());
    }
}
