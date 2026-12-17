package com.tribalbattle.tribal_battle_api.game.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class HeroDtos {

    private HeroDtos() {
    }

    /** {@code item} null takes the item off. */
    public record EquipRequest(String item) {
    }

    public record HeroPlace(UUID id, String name, int x, int y) {
    }

    public record HeroItemResponse(
            String code,
            String label,
            String unit,
            String description,
            double attack,
            double defense,
            double siege,
            boolean found,
            Instant foundAt
    ) {
    }

    public record HeroStats(int attack, int defense, int defenseCavalry, int carry, int minutesPerField) {
    }

    public record HeroResponse(
            /** NONE, TRAINING, HOME or AWAY. */
            String status,
            /** Where the hero lives or trains; null while away or without a hero. */
            HeroPlace village,
            /** End of the training, while training. */
            Instant readyAt,
            String equipped,
            /** Items can only be changed while the hero is not marching or supporting. */
            boolean canEquip,
            HeroStats stats,
            /** First village with a Shrine, where a hero can be summoned; null if none. */
            HeroPlace shrine,
            int itemsFound,
            List<HeroItemResponse> items
    ) {
    }
}
