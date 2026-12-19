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

/** A player trusted to play another player's account (the owner) while they are away. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_sitter")
public class GameSitter {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "owner_player_id", nullable = false)
    private UUID ownerPlayerId;

    @Column(name = "sitter_player_id", nullable = false)
    private UUID sitterPlayerId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** Set when the owner removes the sitter or the sitter gives the account back. */
    @Column(name = "ended_at")
    private Instant endedAt;
}
