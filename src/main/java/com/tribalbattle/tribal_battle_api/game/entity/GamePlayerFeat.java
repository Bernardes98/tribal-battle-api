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

import java.time.LocalDate;
import java.util.UUID;

/** A player's battle feats during one week (weeks start on Monday, UTC). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_player_feat")
public class GamePlayerFeat {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "week_start", nullable = false)
    private LocalDate weekStart;

    /** Population of enemy units defeated while attacking. */
    @Builder.Default
    @Column(nullable = false)
    private Long attack = 0L;

    /** Population of attacking units defeated at the player's villages. */
    @Builder.Default
    @Column(nullable = false)
    private Long defense = 0L;

    /** Resources carried home from raids. */
    @Builder.Default
    @Column(nullable = false)
    private Long loot = 0L;

    @Builder.Default
    @Column(nullable = false)
    private Integer conquests = 0;
}
