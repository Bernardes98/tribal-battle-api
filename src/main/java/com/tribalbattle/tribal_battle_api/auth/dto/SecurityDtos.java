package com.tribalbattle.tribal_battle_api.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Requests and answers of the account security page. */
public final class SecurityDtos {

    private SecurityDtos() {
    }

    public record SecurityStatus(
            String email,
            boolean emailVerified,
            boolean emailVerificationRequired,
            boolean twoFactorEnabled,
            long recoveryCodesLeft
    ) {
    }

    public record VerifyEmailRequest(@NotBlank @Size(max = 200) String token) {
    }

    public record TwoFactorSetup(String secret, String otpauthUrl) {
    }

    public record CodeRequest(@NotBlank @Size(max = 20) String code) {
    }

    public record DisableTwoFactorRequest(
            @NotBlank @Size(max = 72) String password,
            @NotBlank @Size(max = 20) String code
    ) {
    }

    public record RecoveryCodes(List<String> codes) {
    }

    public record Message(String message) {
    }
}
