package com.tribalbattle.tribal_battle_api.auth.controller;

import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.CodeRequest;
import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.DisableTwoFactorRequest;
import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.Message;
import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.RecoveryCodes;
import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.SecurityStatus;
import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.TwoFactorSetup;
import com.tribalbattle.tribal_battle_api.auth.dto.SecurityDtos.VerifyEmailRequest;
import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.auth.service.AccountSecurityService;
import com.tribalbattle.tribal_battle_api.auth.service.AuthService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth")
@Tag(name = "Account security", description = "E-mail confirmation and two-step verification.")
public class AccountSecurityController {

    private final AuthService auth;
    private final AccountSecurityService security;

    @GetMapping("/security")
    public SecurityStatus status(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return security.status(user(authorization));
    }

    @PostMapping("/email/verify")
    public Message verify(@Valid @RequestBody VerifyEmailRequest request) {
        security.verifyEmail(request.token());
        return new Message("E-mail confirmado. Bom jogo!");
    }

    @PostMapping("/email/resend")
    public Message resend(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        AppUser user = user(authorization);
        security.resendVerification(user);
        return new Message("Enviamos um novo link para " + user.getEmail() + ".");
    }

    @PostMapping("/2fa/setup")
    public TwoFactorSetup setUp(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return security.setUp(user(authorization));
    }

    @PostMapping("/2fa/enable")
    public RecoveryCodes enable(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody CodeRequest request) {
        return security.enable(user(authorization), request.code());
    }

    @PostMapping("/2fa/disable")
    public Message disable(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody DisableTwoFactorRequest request) {
        security.disable(user(authorization), request.password(), request.code());
        return new Message("Verificação em duas etapas desligada.");
    }

    @PostMapping("/2fa/recovery-codes")
    public RecoveryCodes recoveryCodes(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody CodeRequest request) {
        return security.regenerateRecoveryCodes(user(authorization), request.code());
    }

    private AppUser user(String authorization) {
        return auth.requireUser(auth.requireBearerToken(authorization));
    }
}
