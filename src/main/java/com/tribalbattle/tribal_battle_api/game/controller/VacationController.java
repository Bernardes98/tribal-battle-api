package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.VacationDtos.VacationRequest;
import com.tribalbattle.tribal_battle_api.game.dto.VacationDtos.VacationResponse;
import com.tribalbattle.tribal_battle_api.game.service.VacationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
@RequestMapping("/api/v1/game/worlds/{worldId}/vacation")
@RequiredArgsConstructor
@Tag(name = "Vacation", description = "Vacation mode: no attacks to or from the player for a few days.")
public class VacationController {

    private final VacationService service;

    @GetMapping
    @Operation(summary = "My vacation: none, booked or running")
    public VacationResponse state(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.state(authorization, worldId);
    }

    @PostMapping
    @Operation(summary = "Book a vacation of 2 to 14 days; it starts after a delay")
    public VacationResponse book(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestBody VacationRequest request
    ) {
        return service.book(authorization, worldId, request.days());
    }

    @DeleteMapping
    @Operation(summary = "Cancel a booked vacation or come back early")
    public VacationResponse end(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.end(authorization, worldId);
    }
}
