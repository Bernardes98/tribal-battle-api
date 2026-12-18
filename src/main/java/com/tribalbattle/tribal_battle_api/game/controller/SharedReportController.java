package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ChatMessageResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.ShareReportRequest;
import com.tribalbattle.tribal_battle_api.game.dto.TribeChatDtos.SharedReportResponse;
import com.tribalbattle.tribal_battle_api.game.service.TribeChatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Shared reports", description = "Reports members share with their tribe through the chat.")
public class SharedReportController {

    private final TribeChatService service;

    @PostMapping("/api/v1/game/reports/{reportId}/share")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Share one of your reports in your tribe's chat")
    public ChatMessageResponse share(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID reportId,
            @Valid @RequestBody(required = false) ShareReportRequest request
    ) {
        return service.shareReport(authorization, reportId, request == null ? null : request.comment());
    }

    @GetMapping("/api/v1/game/worlds/{worldId}/shared-reports/{sharedId}")
    @Operation(summary = "Open a report shared in your tribe's chat")
    public SharedReportResponse open(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID sharedId
    ) {
        return service.sharedReport(authorization, worldId, sharedId);
    }
}
