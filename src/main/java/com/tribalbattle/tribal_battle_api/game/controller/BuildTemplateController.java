package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.AssignRequest;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.TemplateRequest;
import com.tribalbattle.tribal_battle_api.game.dto.BuildTemplateDtos.TemplatesResponse;
import com.tribalbattle.tribal_battle_api.game.service.BuildTemplateService;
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
@RequestMapping("/api/v1/game/worlds/{worldId}/build-templates")
@RequiredArgsConstructor
@Tag(name = "Build templates", description = "Ordered build plans that villages follow on their own.")
public class BuildTemplateController {

    private final BuildTemplateService service;

    @GetMapping
    @Operation(summary = "My templates and which village follows which, with the next step of each")
    public TemplatesResponse overview(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.overview(authorization, worldId);
    }

    @PostMapping
    @Operation(summary = "Create a template")
    public TemplatesResponse create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody TemplateRequest request
    ) {
        return service.create(authorization, worldId, request);
    }

    @PutMapping("/{templateId}")
    @Operation(summary = "Rename a template or change its steps")
    public TemplatesResponse update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID templateId,
            @Valid @RequestBody TemplateRequest request
    ) {
        return service.update(authorization, worldId, templateId, request);
    }

    @DeleteMapping("/{templateId}")
    @Operation(summary = "Delete a template; its villages stop following it")
    public TemplatesResponse delete(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID templateId
    ) {
        return service.delete(authorization, worldId, templateId);
    }

    @PutMapping("/villages/{villageId}")
    @Operation(summary = "Make a village follow a template (templateId null to stop)")
    public TemplatesResponse assign(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID villageId,
            @RequestBody AssignRequest request
    ) {
        return service.assign(authorization, worldId, villageId, request);
    }
}
