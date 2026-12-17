package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** How a player's last attack on a barbarian village went, shown by the farm assistant. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_farm_result")
public class FarmResult {

    /** Won without losses. */
    public static final String CLEAN = "CLEAN";
    /** Won, but lost some units. */
    public static final String LOSSES = "LOSSES";
    /** Lost the battle. */
    public static final String DEFEAT = "DEFEAT";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "target_village_id", nullable = false)
    private UUID targetVillageId;

    @Column(name = "attacked_at", nullable = false)
    private Instant attackedAt;

    @Column(nullable = false, length = 10)
    private String outcome;

    @Column(nullable = false)
    private Long loot;

    @Column(nullable = false)
    private Long capacity;
}
