package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.AbuseDtos.AbuseReportCreated;
import com.tribalbattle.tribal_battle_api.game.dto.AbuseDtos.AbuseReportRequest;
import com.tribalbattle.tribal_battle_api.game.service.AbuseReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/worlds/{worldId}/abuse-reports")
@RequiredArgsConstructor
@Tag(name = "Abuse reports", description = "Players report messages, chat lines, posts and profiles to the administrators.")
public class AbuseReportController {

    private final AbuseReportService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Report something another player wrote")
    public AbuseReportCreated report(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                     @PathVariable UUID worldId, @RequestBody AbuseReportRequest request) {
        return service.report(authorization, worldId, request);
    }
}
