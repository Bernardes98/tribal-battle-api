package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.TutorialResponse;
import com.tribalbattle.tribal_battle_api.game.dto.GameDtos.TutorialStepRequest;
import com.tribalbattle.tribal_battle_api.game.service.TutorialService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/villages/{villageId}/tutorial")
@RequiredArgsConstructor
@Tag(name = "Tutorial", description = "Guided first steps for new players.")
public class TutorialController {

    private final TutorialService service;

    @PostMapping
    @Operation(summary = "Move the tutorial forward to a step")
    public TutorialResponse advance(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @RequestBody TutorialStepRequest request
    ) {
        return service.advance(authorization, villageId, request.step());
    }

    @PostMapping("/finish")
    @Operation(summary = "Finish the tutorial and receive its reward in this village")
    public TutorialResponse finish(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.finish(authorization, villageId);
    }

    @PostMapping("/skip")
    @Operation(summary = "Leave the tutorial without the reward")
    public TutorialResponse skip(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.skip(authorization, villageId);
    }
}
