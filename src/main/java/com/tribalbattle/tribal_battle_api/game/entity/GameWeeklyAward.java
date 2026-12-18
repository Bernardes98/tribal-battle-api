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
import java.time.LocalDate;
import java.util.UUID;

/** A podium place in one category of a week's feat ranking, with its prize. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_weekly_award")
public class GameWeeklyAward {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    /** Monday of the week the feats were made in. */
    @Column(name = "week_start", nullable = false)
    private LocalDate weekStart;

    /** ATTACK, DEFENSE, LOOT or CONQUESTS. */
    @Column(nullable = false, length = 20)
    private String category;

    /** 1, 2 or 3. */
    @Column(nullable = false)
    private Integer place;

    /** The player's points in the category that week. */
    @Column(nullable = false)
    private Long score;

    @Column(nullable = false)
    private Long wood;

    @Column(nullable = false)
    private Long stone;

    @Column(nullable = false)
    private Long iron;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
