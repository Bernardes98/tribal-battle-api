package com.tribalbattle.tribal_battle_api.game.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.Duration;

@Configuration
public class GameClockConfig {

    /**
     * Game time. {@code app.game.clock-offset} (env {@code GAME_CLOCK_OFFSET}, e.g. {@code PT14H}) moves it
     * forward for local testing, such as playing at night during the day. Leave it at zero in production.
     */
    @Bean
    public Clock gameClock(@Value("${app.game.clock-offset:PT0S}") Duration offset) {
        return offset.isZero() ? Clock.systemUTC() : Clock.offset(Clock.systemUTC(), offset);
    }
}
