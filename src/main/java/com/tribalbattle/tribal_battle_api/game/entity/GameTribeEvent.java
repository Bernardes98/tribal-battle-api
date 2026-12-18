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

/** One line of a tribe's history, written as it happened. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_tribe_event")
public class GameTribeEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tribe_id", nullable = false)
    private UUID tribeId;

    /** See {@code TribeHistory.Kind}. */
    @Column(nullable = false, length = 20)
    private String kind;

    @Column(nullable = false, length = 300)
    private String text;

    /** The player the line is about, for a link. */
    @Column(name = "player_id")
    private UUID playerId;

    /** The village the line is about, for a link to the map. */
    private Integer x;

    private Integer y;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
