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

    /** Whether players may summon a hero in this world. */
    @Builder.Default
    @Column(name = "hero_enabled", nullable = false)
    private Boolean heroEnabled = true;

    /** Whether defense is stronger at night in this world. */
    @Builder.Default
    @Column(name = "night_enabled", nullable = false)
    private Boolean nightEnabled = true;

    /** Whether attacking a much smaller player is weakened by morale. */
    @Builder.Default
    @Column(name = "morale_enabled", nullable = false)
    private Boolean moraleEnabled = true;

    /** Whether the rotating world events (festivals, war drums, loot moon) happen. */
    @Builder.Default
    @Column(name = "events_enabled", nullable = false)
    private Boolean eventsEnabled = true;

    /** Hours of beginner protection, before world speed; null uses the server's setting. */
    @Column(name = "beginner_protection_hours")
    private Integer beginnerProtectionHours;

    /** Set on a private world: only who has the code can join. */
    @Column(name = "invite_code", length = 12, unique = true)
    private String inviteCode;

    /** Set on a season world: its number, counted across the server. */
    @Column(name = "season_number")
    private Integer seasonNumber;

    /** When a season world closes, whoever is ahead. */
    @Column(name = "season_ends_at")
    private Instant seasonEndsAt;

    /** The final classification of an ended season, as JSON ({@code SeasonDtos.FinalStandings}). */
    @Column(name = "season_result", columnDefinition = "TEXT")
    private String seasonResult;

    public boolean isSeason() {
        return seasonNumber != null;
    }

    public boolean isPrivateWorld() {
        return inviteCode != null;
    }

    public boolean heroOn() {
        return !Boolean.FALSE.equals(heroEnabled);
    }

    public boolean nightOn() {
        return !Boolean.FALSE.equals(nightEnabled);
    }

    public boolean moraleOn() {
        return !Boolean.FALSE.equals(moraleEnabled);
    }

    public boolean eventsOn() {
        return !Boolean.FALSE.equals(eventsEnabled);
    }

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
