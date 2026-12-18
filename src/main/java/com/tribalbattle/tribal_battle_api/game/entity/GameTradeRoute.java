package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A standing order: every few hours, merchants carry resources from one of the player's villages to another. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_trade_route")
public class GameTradeRoute {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "origin_village_id", nullable = false)
    private UUID originVillageId;

    @Column(name = "target_village_id", nullable = false)
    private UUID targetVillageId;

    @Builder.Default
    @Column(nullable = false)
    private long wood = 0;

    @Builder.Default
    @Column(nullable = false)
    private long stone = 0;

    @Builder.Default
    @Column(nullable = false)
    private long iron = 0;

    @Builder.Default
    @Column(name = "keep_wood", nullable = false)
    private long keepWood = 0;

    @Builder.Default
    @Column(name = "keep_stone", nullable = false)
    private long keepStone = 0;

    @Builder.Default
    @Column(name = "keep_iron", nullable = false)
    private long keepIron = 0;

    @Column(name = "interval_minutes", nullable = false)
    private int intervalMinutes;

    @Builder.Default
    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "next_run_at", nullable = false)
    private Instant nextRunAt;

    @Column(name = "last_run_at")
    private Instant lastRunAt;

    /** SENT, NO_MARKET, NO_MERCHANTS or NO_RESOURCES. */
    @Column(name = "last_status", length = 20)
    private String lastStatus;

    @Builder.Default
    @Column(name = "last_sent", nullable = false)
    private long lastSent = 0;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Version
    @Builder.Default
    private long version = 0;
}
