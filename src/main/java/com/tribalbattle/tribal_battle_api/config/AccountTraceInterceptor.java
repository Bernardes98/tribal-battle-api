package com.tribalbattle.tribal_battle_api.config;

import com.tribalbattle.tribal_battle_api.auth.service.AuthService;
import com.tribalbattle.tribal_battle_api.game.service.AccountLinks;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Notes, before each game request, the device and network the account plays from (see {@link AccountLinks}).
 * The same account, device and network are written at most once every few minutes.
 */
@Configuration
@RequiredArgsConstructor
public class AccountTraceInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private static final long REFRESH_MILLIS = 10 * 60 * 1000L;

    private final AuthService authService;
    private final AccountLinks links;
    private final Map<String, Long> recent = new ConcurrentHashMap<>();

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/game/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.startsWith("Bearer ") || "OPTIONS".equals(request.getMethod())) {
            return true;
        }
        String device = links.deviceHash(request);
        String network = links.networkHash(request);
        if (device == null && network == null) {
            return true;
        }
        String key = Objects.hash(authorization, device, network) + ":" + authorization.length();
        long now = System.currentTimeMillis();
        Long last = recent.get(key);
        if (last != null && now - last < REFRESH_MILLIS) {
            return true;
        }
        try {
            links.record(authService.requireUser(authorization.substring(7).trim()).getId(), device, network);
            if (recent.size() > 20_000) {
                recent.clear();
            }
            recent.put(key, now);
        } catch (RuntimeException ignored) {
            // A bad token is answered by the endpoint itself.
        }
        return true;
    }
}
