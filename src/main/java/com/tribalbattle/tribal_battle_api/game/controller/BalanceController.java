package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.BalanceDtos.BalanceResponse;
import com.tribalbattle.tribal_battle_api.game.service.BalanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/game/worlds/{worldId}/market/balance")
@Tag(name = "Market", description = "Spread resources over your own villages.")
public class BalanceController {

    private final BalanceService service;

    @GetMapping
    @Operation(summary = "Preview the merchant trips that would even out your villages")
    public BalanceResponse preview(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.preview(authorization, worldId);
    }

    @PostMapping
    @Operation(summary = "Send the merchants of the balance plan")
    public BalanceResponse send(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.send(authorization, worldId);
    }
}
