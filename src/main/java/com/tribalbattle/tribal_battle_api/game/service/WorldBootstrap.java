package com.tribalbattle.tribal_battle_api.game.service;

import com.tribalbattle.tribal_battle_api.game.entity.GameWorld;
import com.tribalbattle.tribal_battle_api.game.repository.GameWorldRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Makes sure at least one world exists so players can join right away.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorldBootstrap implements ApplicationRunner {

    private final GameWorldRepository worldRepository;


    @Value("${app.game.default-world.slug:mundo-1}")
    private String slug;

    @Value("${app.game.default-world.name:Mundo 1}")
    private String name;

    @Value("${app.game.default-world.size:1000}")
    private int size;

    @Value("${app.game.default-world.speed:1}")
    private double speed;

    @Value("${app.game.default-world.unit-speed:1}")
    private double unitSpeed;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (worldRepository.findBySlug(slug).isPresent()) {
            return;
        }
        worldRepository.save(GameWorld.builder()
                .slug(slug)
                .name(name)
                .size(size)
                .speed(speed)
                .unitSpeed(unitSpeed)
                .build());
        log.info("Created default game world {} (speed {})", slug, speed);
    }
}
