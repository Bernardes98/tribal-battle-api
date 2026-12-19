package com.tribalbattle.tribal_battle_api.admin.controller;

import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminOverview;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminReport;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminUser;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.AdminWorld;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.BanRequest;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.CreateWorldRequest;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.LinksResponse;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.ResolveReportRequest;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.WordsRequest;
import com.tribalbattle.tribal_battle_api.admin.dto.AdminDtos.WordsResponse;
import com.tribalbattle.tribal_battle_api.admin.service.AdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
@Tag(name = "Admin", description = "Linked accounts, bans, worlds, abuse reports and the word filter. Administrators only.")
public class AdminController {

    private final AdminService service;

    @GetMapping("/overview")
    @Operation(summary = "Counts and worlds")
    public AdminOverview overview(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return service.overview(authorization);
    }

    @GetMapping("/users")
    @Operation(summary = "Find accounts by e-mail, account name or player name")
    public List<AdminUser> users(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                 @RequestParam(value = "q", required = false) String query) {
        return service.users(authorization, query);
    }

    @PostMapping("/users/{userId}/ban")
    @Operation(summary = "Ban an account for some days (0 or empty: for good)")
    public AdminUser ban(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                         @PathVariable UUID userId, @RequestBody(required = false) BanRequest request) {
        return service.ban(authorization, userId, request);
    }

    @DeleteMapping("/users/{userId}/ban")
    @Operation(summary = "Lift a ban")
    public AdminUser unban(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                           @PathVariable UUID userId) {
        return service.unban(authorization, userId);
    }

    @PostMapping("/worlds")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Open a new world")
    public AdminWorld createWorld(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                  @RequestBody CreateWorldRequest request) {
        return service.createWorld(authorization, request);
    }

    @PostMapping("/worlds/{worldId}/invite")
    @Operation(summary = "A new invitation code for a private world; the old link stops working")
    public AdminWorld newInvite(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                @PathVariable UUID worldId) {
        return service.newInvite(authorization, worldId);
    }

    @PostMapping("/worlds/{worldId}/end")
    @Operation(summary = "Close a world for good, without a winner")
    public AdminWorld endWorld(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                               @PathVariable UUID worldId) {
        return service.endWorld(authorization, worldId);
    }

    @GetMapping("/worlds/{worldId}/links")
    @Operation(summary = "Accounts of a world that share a device or a network")
    public LinksResponse links(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                               @PathVariable UUID worldId) {
        return service.links(authorization, worldId);
    }

    @GetMapping("/reports")
    @Operation(summary = "Abuse reports: OPEN (default) or CLOSED")
    public List<AdminReport> reports(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                     @RequestParam(value = "status", required = false) String status) {
        return service.reports(authorization, status);
    }

    @PostMapping("/reports/{reportId}/resolve")
    @Operation(summary = "Close an abuse report, optionally removing the text and banning the author")
    public AdminReport resolve(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                               @PathVariable UUID reportId, @RequestBody ResolveReportRequest request) {
        return service.resolve(authorization, reportId, request);
    }

    @GetMapping("/words")
    @Operation(summary = "Words the filter hides")
    public WordsResponse words(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return service.words(authorization);
    }

    @PutMapping("/words")
    @Operation(summary = "Replace the list of words the filter hides")
    public WordsResponse saveWords(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                   @RequestBody WordsRequest request) {
        return service.saveWords(authorization, request == null ? null : request.words());
    }
}
