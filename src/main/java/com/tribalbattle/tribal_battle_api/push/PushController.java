package com.tribalbattle.tribal_battle_api.push;

import com.tribalbattle.tribal_battle_api.auth.entity.AppUser;
import com.tribalbattle.tribal_battle_api.auth.service.AuthService;
import com.tribalbattle.tribal_battle_api.push.PushDtos.PushConfig;
import com.tribalbattle.tribal_battle_api.push.PushDtos.PushPreferences;
import com.tribalbattle.tribal_battle_api.push.PushDtos.PushStatus;
import com.tribalbattle.tribal_battle_api.push.PushDtos.SubscribeRequest;
import com.tribalbattle.tribal_battle_api.push.PushDtos.TestResult;
import com.tribalbattle.tribal_battle_api.push.PushDtos.UnsubscribeRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/push")
@Tag(name = "Notifications", description = "Phone and browser notifications (Web Push).")
public class PushController {

    private final AuthService auth;
    private final PushService push;

    @GetMapping("/config")
    public PushConfig config() {
        return new PushConfig(true, push.publicKey());
    }

    @GetMapping
    public PushStatus status(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        return push.status(user(authorization).getId());
    }

    @PostMapping("/subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void subscribe(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent,
            @Valid @RequestBody SubscribeRequest request) {
        push.subscribe(user(authorization).getId(), request, userAgent);
    }

    @PostMapping("/subscriptions/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @Valid @RequestBody UnsubscribeRequest request) {
        push.unsubscribe(user(authorization).getId(), request.endpoint());
    }

    @PutMapping("/preferences")
    public PushStatus preferences(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
            @RequestBody PushPreferences preferences) {
        return push.savePreferences(user(authorization).getId(), preferences);
    }

    @PostMapping("/test")
    public TestResult test(@RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        AppUser user = user(authorization);
        int devices = push.deliver(user.getId(), PushKind.TEST, "Tribal Battle", "As notificações estão funcionando, " + user.getDisplayName() + "!", "/conta");
        return new TestResult(devices, devices == 0
                ? "Nenhum aparelho recebeu. Ative as notificações neste aparelho e tente de novo."
                : devices == 1 ? "Notificação enviada para 1 aparelho." : "Notificação enviada para " + devices + " aparelhos.");
    }

    private AppUser user(String authorization) {
        return auth.requireUser(auth.requireBearerToken(authorization));
    }
}
