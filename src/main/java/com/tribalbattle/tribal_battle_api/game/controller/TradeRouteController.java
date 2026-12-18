package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.TradeRouteDtos.TradeRouteRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TradeRouteDtos.TradeRoutesResponse;
import com.tribalbattle.tribal_battle_api.game.service.TradeRouteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/worlds/{worldId}/trade-routes")
@RequiredArgsConstructor
@Tag(name = "Trade routes", description = "Automatic, repeating resource shipments between the player's villages.")
public class TradeRouteController {

    private final TradeRouteService service;

    @GetMapping
    @Operation(summary = "My trade routes")
    public TradeRoutesResponse routes(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.routes(authorization, worldId);
    }

    @PostMapping
    @Operation(summary = "Create a trade route; the first shipment leaves on the next run")
    public TradeRoutesResponse create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @RequestBody TradeRouteRequest request
    ) {
        return service.create(authorization, worldId, request);
    }

    @PutMapping("/{routeId}")
    @Operation(summary = "Change a trade route, or pause it with active=false")
    public TradeRoutesResponse update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID routeId,
            @RequestBody TradeRouteRequest request
    ) {
        return service.update(authorization, worldId, routeId, request);
    }

    @DeleteMapping("/{routeId}")
    @Operation(summary = "Delete a trade route")
    public TradeRoutesResponse delete(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID routeId
    ) {
        return service.delete(authorization, worldId, routeId);
    }
}
