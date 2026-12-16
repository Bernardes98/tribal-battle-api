package com.tribalbattle.tribal_battle_api.game.controller;

import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.CreateOfferRequest;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.MarketPreviewResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.MarketResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.OfferResponse;
import com.tribalbattle.tribal_battle_api.game.dto.MarketDtos.SendResourcesRequest;
import com.tribalbattle.tribal_battle_api.game.service.MarketService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/game/villages/{villageId}/market")
@RequiredArgsConstructor
@Tag(name = "Market", description = "Merchants, resource transports and trade offers.")
public class MarketController {

    private final MarketService service;

    @GetMapping
    @Operation(summary = "Merchants, transports and own offers of a village")
    public MarketResponse market(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.market(authorization, villageId);
    }

    @GetMapping("/preview")
    @Operation(summary = "Distance and merchant travel time to a village")
    public MarketPreviewResponse preview(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @RequestParam UUID targetVillageId
    ) {
        return service.preview(authorization, villageId, targetVillageId);
    }

    @PostMapping("/transports")
    @Operation(summary = "Send resources to another player's village")
    public MarketResponse send(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody SendResourcesRequest request
    ) {
        return service.send(authorization, villageId, request);
    }

    @GetMapping("/offers")
    @Operation(summary = "Other villages' offers, nearest first")
    public List<OfferResponse> offers(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId
    ) {
        return service.offers(authorization, villageId);
    }

    @PostMapping("/offers")
    @Operation(summary = "Publish an offer; the offered resources and merchants are reserved")
    public MarketResponse createOffer(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @Valid @RequestBody CreateOfferRequest request
    ) {
        return service.createOffer(authorization, villageId, request);
    }

    @DeleteMapping("/offers/{offerId}")
    @Operation(summary = "Withdraw an own offer")
    public MarketResponse cancelOffer(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID offerId
    ) {
        return service.cancelOffer(authorization, villageId, offerId);
    }

    @PostMapping("/offers/{offerId}/accept")
    @Operation(summary = "Accept another village's offer from this village")
    public MarketResponse accept(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @PathVariable UUID villageId,
            @PathVariable UUID offerId
    ) {
        return service.acceptOffer(authorization, villageId, offerId);
    }
}
