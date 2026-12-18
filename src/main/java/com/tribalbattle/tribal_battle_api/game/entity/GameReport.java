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

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_report")
public class GameReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    /** ATTACK_WON, ATTACK_LOST, SCOUT, DEFENSE_WON, DEFENSE_LOST, SUPPORT_ARRIVED, SUPPORT_RETURNED. */
    @Column(nullable = false, length = 30)
    private String kind;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    @Column(name = "read_at")
    private Instant readAt;

    /** Starred reports stay apart from the rest and are skipped by "delete read". */
    @Builder.Default
    @Column(nullable = false)
    private boolean starred = false;
}
