package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.SupportRequestDtos.SupportRequestBody;
import com.tribalbattle.tribal_battle_api.game.dto.SupportRequestDtos.SupportRequestsResponse;
import com.tribalbattle.tribal_battle_api.game.service.SupportRequestService;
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
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Support requests", description = "Members asking their tribe to defend a village.")
public class SupportRequestController {

    private final SupportRequestService service;

    @GetMapping("/worlds/{worldId}/support-requests")
    @Operation(summary = "Open support requests of your tribe, the most urgent first")
    public SupportRequestsResponse list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.list(authorization, worldId);
    }

    @PostMapping("/villages/{villageId}/support-request")
    @Operation(summary = "Ask your tribe to defend this village; asking again updates the note")
    public SupportRequestsResponse request(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody(required = false) SupportRequestBody body
    ) {
        return service.request(authorization, villageId, body == null ? null : body.note());
    }

    @DeleteMapping("/support-requests/{requestId}")
    @Operation(summary = "Close a support request (its owner or a tribe leader)")
    public SupportRequestsResponse close(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID requestId
    ) {
        return service.close(authorization, requestId);
    }
}
