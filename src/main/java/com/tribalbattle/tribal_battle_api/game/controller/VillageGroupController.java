package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.VillageGroupDtos.GroupRequest;
import com.tribalbattle.tribal_battle_api.game.dto.VillageGroupDtos.GroupsResponse;
import com.tribalbattle.tribal_battle_api.game.service.VillageGroupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/game/worlds/{worldId}/village-groups")
@Tag(name = "Village groups", description = "Named, coloured groups of your own villages, to filter the village lists.")
public class VillageGroupController {

    private final VillageGroupService service;

    @GetMapping
    @Operation(summary = "Your village groups, by name")
    public GroupsResponse list(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId
    ) {
        return service.list(authorization, worldId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a village group")
    public GroupsResponse create(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @Valid @RequestBody GroupRequest request
    ) {
        return service.create(authorization, worldId, request);
    }

    @PutMapping("/{groupId}")
    @Operation(summary = "Rename or recolour a group, or replace its villages")
    public GroupsResponse update(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID groupId,
            @Valid @RequestBody GroupRequest request
    ) {
        return service.update(authorization, worldId, groupId, request);
    }

    @DeleteMapping("/{groupId}")
    @Operation(summary = "Delete a group (the villages stay)")
    public GroupsResponse delete(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID worldId,
            @PathVariable UUID groupId
    ) {
        return service.delete(authorization, worldId, groupId);
    }
}
