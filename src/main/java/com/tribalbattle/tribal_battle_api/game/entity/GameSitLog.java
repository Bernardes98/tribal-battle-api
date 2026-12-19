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

/** One thing a sitter did on the owner's account, so the owner can see it later. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_sit_log")
public class GameSitLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "sitter_id", nullable = false)
    private UUID sitterId;

    @Column(name = "owner_player_id", nullable = false)
    private UUID ownerPlayerId;

    @Column(nullable = false, length = 120)
    private String action;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
