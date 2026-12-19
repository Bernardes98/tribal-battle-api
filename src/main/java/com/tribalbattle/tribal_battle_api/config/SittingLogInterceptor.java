package com.tribalbattle.tribal_battle_api.config;

import com.tribalbattle.tribal_battle_api.game.entity.GameSitter;
import com.tribalbattle.tribal_battle_api.game.rules.SitActions;
import com.tribalbattle.tribal_battle_api.game.service.GameAccess;
import com.tribalbattle.tribal_battle_api.game.service.SitterService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Writes down every successful change a sitter makes on the account they sit. */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class SittingLogInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private final SitterService sitters;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/game/**");
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        if ("GET".equals(request.getMethod()) || "OPTIONS".equals(request.getMethod())
                || ex != null || response.getStatus() >= 400) {
            return;
        }
        if (!(request.getAttribute(GameAccess.SITTING_ATTRIBUTE) instanceof GameSitter sitting)) {
            return;
        }
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        String action = SitActions.describe(request.getMethod(), pattern == null ? null : pattern.toString());
        if (action == null) {
            return;
        }
        try {
            sitters.log(sitting, action);
        } catch (RuntimeException failure) {
            log.warn("Could not record a sitter action", failure);
        }
    }
}
