package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.ApplyRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.DecisionRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.RecruitingRequest;
import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.RecruitingResponse;
import com.tribalbattle.tribal_battle_api.game.dto.ApplicationDtos.TribeApplicationsResponse;
import com.tribalbattle.tribal_battle_api.game.dto.TribeDtos.TribeResponse;
import com.tribalbattle.tribal_battle_api.game.service.TribeApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Tribe applications", description = "Tribes recruiting and players applying to them.")
public class TribeApplicationController {

    private final TribeApplicationService service;

    @PutMapping("/tribes/{tribeId}/recruiting")
    @Operation(summary = "Open or close the tribe to applications, with what it looks for (leaders)")
    public TribeResponse setRecruiting(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody RecruitingRequest request
    ) {
        return service.setRecruiting(authorization, tribeId, request.recruiting(), request.text());
    }

    @GetMapping("/tribes/{tribeId}/applications")
    @Operation(summary = "Applications waiting for an answer (leaders)")
    public TribeApplicationsResponse pending(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId
    ) {
        return service.pending(authorization, tribeId);
    }

    @PostMapping("/applications/{applicationId}/accept")
    @Operation(summary = "Accept an application: the player joins the tribe (leaders)")
    public TribeApplicationsResponse accept(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID applicationId
    ) {
        return service.accept(authorization, applicationId);
    }

    @PostMapping("/applications/{applicationId}/decline")
    @Operation(summary = "Decline an application, with an optional answer (leaders)")
    public TribeApplicationsResponse decline(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID applicationId,
            @Valid @RequestBody(required = false) DecisionRequest request
    ) {
        return service.decline(authorization, applicationId, request == null ? null : request.answer());
    }

    @GetMapping("/worlds/{worldId}/recruiting")
    @Operation(summary = "Tribes recruiting and your applications")
    public RecruitingResponse recruiting(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.recruiting(authorization, worldId);
    }

    @PostMapping("/tribes/{tribeId}/applications")
    @Operation(summary = "Apply to a tribe that is recruiting")
    public RecruitingResponse apply(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID tribeId,
            @Valid @RequestBody(required = false) ApplyRequest request
    ) {
        return service.apply(authorization, tribeId, request == null ? null : request.message());
    }

    @DeleteMapping("/applications/{applicationId}")
    @Operation(summary = "Take back your application")
    public RecruitingResponse withdraw(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID applicationId
    ) {
        return service.withdraw(authorization, applicationId);
    }
}
