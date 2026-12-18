package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.ScheduledCommandDtos.ScheduleCommandRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ScheduledCommandDtos.ScheduledCommandsResponse;
import com.tribalbattle.tribal_battle_api.game.service.ScheduledCommandService;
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
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Scheduled commands", description = "Attacks and supports sent automatically at a chosen time.")
public class ScheduledCommandController {

    private final ScheduledCommandService service;

    @GetMapping("/worlds/{worldId}/scheduled-commands")
    @Operation(summary = "My scheduled sends: pending, plus the latest sent or failed")
    public ScheduledCommandsResponse list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.list(authorization, worldId);
    }

    @PostMapping("/villages/{villageId}/scheduled-commands")
    @Operation(summary = "Schedule an attack or support to leave at sendAt, or to land at arriveAt")
    public ScheduledCommandsResponse schedule(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @RequestBody ScheduleCommandRequest request
    ) {
        return service.schedule(authorization, villageId, request);
    }

    @DeleteMapping("/worlds/{worldId}/scheduled-commands/{scheduledId}")
    @Operation(summary = "Cancel a scheduled send that has not left yet")
    public ScheduledCommandsResponse cancel(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID scheduledId
    ) {
        return service.cancel(authorization, worldId, scheduledId);
    }
}
