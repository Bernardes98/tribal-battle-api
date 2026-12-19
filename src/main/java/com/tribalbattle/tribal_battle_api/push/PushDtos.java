package com.tribalbattle.tribal_battle_api.push;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class PushDtos {

    private PushDtos() {
    }

    /** @param publicKey the VAPID key the browser subscribes with (base64url) */
    public record PushConfig(boolean enabled, String publicKey) {
    }

    public record SubscriptionKeys(@NotBlank @Size(max = 200) String p256dh, @NotBlank @Size(max = 100) String auth) {
    }

    /** The JSON of a browser's {@code PushSubscription}, as {@code subscription.toJSON()} gives it. */
    public record SubscribeRequest(@NotBlank @Size(max = 1000) String endpoint, @NotNull @Valid SubscriptionKeys keys) {
    }

    public record UnsubscribeRequest(@NotBlank @Size(max = 1000) String endpoint) {
    }

    public record PushPreferences(boolean attacks, boolean builds, boolean recruits, boolean messages, boolean support) {
    }

    public record PushDevice(String endpointEnd, String label, Instant createdAt, Instant lastSuccessAt) {
    }

    public record PushStatus(PushPreferences preferences, List<PushDevice> devices) {
    }

    public record TestResult(int devices, String message) {
    }
}
