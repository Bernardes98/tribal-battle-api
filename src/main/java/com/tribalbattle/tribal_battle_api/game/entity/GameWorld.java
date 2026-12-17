package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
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
@Table(name = "game_world")
public class GameWorld {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 50)
    private String slug;

    @Column(nullable = false, length = 100)
    private String name;

    /** Map is {@code size x size} fields, coordinates 0..size-1. */
    @Column(nullable = false)
    private Integer size;

    /** Multiplies production and divides build/recruit times. */
    @Column(nullable = false)
    private Double speed;

    /** Divides travel times. */
    @Column(name = "unit_speed", nullable = false)
    private Double unitSpeed;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Tribe currently above the domination target, and since when. */
    @Column(name = "domination_tribe_id")
    private UUID dominationTribeId;

    @Column(name = "domination_since")
    private Instant dominationSince;

    /** Set when a tribe held the domination long enough; the world is then closed. */
    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "winner_tribe_id")
    private UUID winnerTribeId;

    @Column(name = "winner_tribe_name", length = 100)
    private String winnerTribeName;

    @Column(name = "winner_tribe_tag", length = 10)
    private String winnerTribeTag;

    public boolean isEnded() {
        return endedAt != null;
    }

    @PrePersist
    public void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
