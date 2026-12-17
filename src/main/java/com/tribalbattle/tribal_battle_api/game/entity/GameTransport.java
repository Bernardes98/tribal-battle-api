package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

/**
 * Merchants carrying resources to a village and then walking back empty.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_transport")
public class GameTransport {

    public enum Status {
        OUTBOUND,
        RETURNING
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    /** Village that owns the merchants. */
    @Column(name = "origin_village_id", nullable = false)
    private UUID originVillageId;

    @Column(name = "target_village_id", nullable = false)
    private UUID targetVillageId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(nullable = false)
    private Long wood;

    @Column(nullable = false)
    private Long stone;

    @Column(nullable = false)
    private Long iron;

    /** Gold coins carried; only between villages of the same player. */
    @Builder.Default
    @Column(nullable = false)
    private Integer coins = 0;

    @Column(nullable = false)
    private Integer merchants;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt;

    @Column(name = "arrives_at", nullable = false)
    private Instant arrivesAt;

    /** Set when the transport comes from an accepted market offer. */
    @Column(name = "trade", nullable = false)
    private Boolean trade;
}
