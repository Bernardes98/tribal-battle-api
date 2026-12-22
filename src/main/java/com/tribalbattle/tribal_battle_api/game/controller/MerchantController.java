package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.MerchantDtos.MerchantResponse;
import com.tribalbattle.tribal_battle_api.game.service.MerchantService;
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
@RequestMapping("/api/v1/game")
@RequiredArgsConstructor
@Tag(name = "Merchant", description = "The travelling merchant and his trades.")
public class MerchantController {

    private final MerchantService service;

    @GetMapping("/villages/{villageId}/merchant")
    @Operation(summary = "Whether the merchant is here, until when, and his offers for this village")
    public MerchantResponse view(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.view(authorization, villageId);
    }

    @PostMapping("/villages/{villageId}/merchant/{offer}")
    @Operation(summary = "Take one of the merchant's offers with this village's resources")
    public MerchantResponse trade(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable int offer
    ) {
        return service.trade(authorization, villageId, offer);
    }
}
