package com.tribalbattle.tribal_battle_api.game.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
public class GameClockConfig {

    @Bean
    public Clock gameClock() {
        return Clock.systemUTC();
    }
}
