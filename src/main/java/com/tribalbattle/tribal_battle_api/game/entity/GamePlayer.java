package com.tribalbattle.tribal_battle_api.game.entity;

import com.tribalbattle.tribal_battle_api.game.rules.HeroItem;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "game_player")
public class GamePlayer {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 50)
    private String name;

    /** Item the hero carries, or null. */
    @Enumerated(EnumType.STRING)
    @Column(name = "hero_item", length = 30)
    private HeroItem heroItem;

    /** End of the beginner protection, or null when it is over. */
    @Column(name = "protected_until")
    private Instant protectedUntil;

    /** Step of the guided tutorial; {@code Tutorial.FINISHED} once it is over or skipped. */
    @Builder.Default
    @Column(name = "tutorial_step", nullable = false)
    private int tutorialStep = 0;

    /** Day of the week (1..7) of the last daily chest opened; 0 before the first. */
    @Builder.Default
    @Column(name = "daily_streak", nullable = false)
    private int dailyStreak = 0;

    /** World day the last daily chest was opened, or null. */
    @Column(name = "daily_claimed_on")
    private java.time.LocalDate dailyClaimedOn;

    /** How many expeditions were collected: picks the next set of offers. */
    @Builder.Default
    @Column(name = "expedition_round", nullable = false)
    private int expeditionRound = 0;

    /** The offer (0..2) out on an expedition now, or null. */
    @Column(name = "expedition_slot")
    private Integer expeditionSlot;

    @Column(name = "expedition_started_at")
    private java.time.Instant expeditionStartedAt;

    @Column(name = "expedition_ends_at")
    private java.time.Instant expeditionEndsAt;

    /** What the expedition out now brings back, fixed when it left. */
    @Column(name = "expedition_wood")
    private Long expeditionWood;

    @Column(name = "expedition_stone")
    private Long expeditionStone;

    @Column(name = "expedition_iron")
    private Long expeditionIron;

    /** Vacation mode: no attacks to or from this player between start and end. */
    @Column(name = "vacation_starts_at")
    private Instant vacationStartsAt;

    @Column(name = "vacation_ends_at")
    private Instant vacationEndsAt;

    /** A new vacation can be booked from this moment on, or null. */
    @Column(name = "vacation_available_at")
    private Instant vacationAvailableAt;

    /** Coat of arms, as {@link com.tribalbattle.tribal_battle_api.game.rules.Crest#format()} writes it; null = the default one. */
    @Column(length = 80)
    private String crest;

    @Column(length = 60)
    private String motto;

    @Column(length = 500)
    private String about;

    /** Up to three medal codes shown on top of the profile, comma separated; null = none. */
    @Column(name = "featured_medals", length = 130)
    private String featuredMedals;

    /** Whether other players may write on this player's profile wall. */
    @Builder.Default
    @Column(name = "wall_open", nullable = false)
    private Boolean wallOpen = true;

    public boolean wallIsOpen() {
        return !Boolean.FALSE.equals(wallOpen);
    }

    public java.util.List<String> featured() {
        return featuredMedals == null || featuredMedals.isBlank() ? java.util.List.of() : java.util.List.of(featuredMedals.split(","));
    }

    /** When the player last opened this world; drives the "welcome back" summary. */
    @Column(name = "last_visit_at")
    private Instant lastVisitAt;

    /** Code of the achievement whose title the player shows; null = none. */
    @Column(length = 40)
    private String title;

    /** Alert, sound and display preferences, as JSON; null = the defaults. */
    @Column(length = 1000)
    private String settings;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public boolean isOnVacationAt(Instant now) {
        return vacationStartsAt != null && vacationEndsAt != null
                && !now.isBefore(vacationStartsAt) && now.isBefore(vacationEndsAt);
    }

    /** End of the vacation in force at {@code now}, or null. */
    public Instant vacationUntil(Instant now) {
        return isOnVacationAt(now) ? vacationEndsAt : null;
    }

    public boolean isProtectedAt(Instant now) {
        return protectedUntil != null && protectedUntil.isAfter(now);
    }

    @PrePersist
    public void prePersist() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
