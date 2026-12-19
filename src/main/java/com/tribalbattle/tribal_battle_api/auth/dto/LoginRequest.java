package com.tribalbattle.tribal_battle_api.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(

        @NotBlank
        @Email
        @Size(max = 254)
        String email,

        @NotBlank
        @Size(
                min = 8,
                max = 72
        )
        String password,
        /** Authenticator or recovery code, for accounts with two-step verification. */
        @Size(max = 20)
        String code
) {
}
