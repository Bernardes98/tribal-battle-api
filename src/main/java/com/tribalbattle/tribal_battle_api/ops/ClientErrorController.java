package com.tribalbattle.tribal_battle_api.ops;

import com.tribalbattle.tribal_battle_api.admin.service.AdminService;
import com.tribalbattle.tribal_battle_api.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@Tag(name = "Client errors", description = "Errors seen in players' browsers.")
public class ClientErrorController {

    private final ClientErrorService service;
    private final AuthService auth;
    private final AdminService admin;

    public record ClientErrorRequest(@Size(max = 2000) String message, @Size(max = 20000) String stack, @Size(max = 2000) String url,
                                     @Size(max = 100) String release, @Size(max = 20) String kind) {
    }

    public record ClientErrorResponse(UUID id, String kind, String message, String stack, String url, String userAgent,
                                      String release, long occurrences, int affectedUsers, Instant firstSeen, Instant lastSeen,
                                      Instant resolvedAt) {
        static ClientErrorResponse of(ClientError e) {
            return new ClientErrorResponse(e.getId(), e.getKind(), e.getMessage(), e.getStack(), e.getUrl(), e.getUserAgent(),
                    e.getReleaseTag(), e.getOccurrences(), e.getAffectedUsers(), e.getFirstSeen(), e.getLastSeen(), e.getResolvedAt());
        }
    }

    @PostMapping("/api/v1/client-errors")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "The site reports an error it hit; no sign-in needed")
    public void report(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                       @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
                       @RequestBody ClientErrorRequest request) {
        UUID userId = null;
        if (authorization != null) {
            try {
                userId = auth.requireUser(auth.requireBearerToken(authorization)).getId();
            } catch (RuntimeException ignored) {
                // An expired session still reports the error, without a player.
            }
        }
        service.record(new ClientErrorService.Report(request.message(), request.stack(), request.url(), request.release(), request.kind()),
                userAgent, userId);
    }

    @GetMapping("/api/v1/admin/client-errors")
    public List<ClientErrorResponse> list(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                          @RequestParam(defaultValue = "false") boolean resolved) {
        admin.requireAdmin(authorization);
        return service.list(resolved).stream().map(ClientErrorResponse::of).toList();
    }

    @PostMapping("/api/v1/admin/client-errors/{id}/resolve")
    public ClientErrorResponse resolve(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
                                       @PathVariable UUID id) {
        admin.requireAdmin(authorization);
        return ClientErrorResponse.of(service.resolve(id));
    }

    @PostMapping("/api/v1/admin/client-errors/resolve-all")
    public java.util.Map<String, Integer> resolveAll(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        admin.requireAdmin(authorization);
        return java.util.Map.of("resolved", service.resolveAll());
    }
}
