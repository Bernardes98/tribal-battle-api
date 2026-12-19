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

/** A cosmetic an account won in a season; it stays with the account for good. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "account_season_reward")
public class AccountSeasonReward {

    /** PROFILE: a frame for the profile, by the player's place. CREST: a frame for the crest, by the tribe's place. */
    public enum Kind { PROFILE, CREST }

    /** WOOD is for everyone who finished the season with a village. */
    public enum Tier { GOLD, SILVER, BRONZE, WOOD }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "world_id", nullable = false)
    private UUID worldId;

    @Column(name = "season_number", nullable = false)
    private Integer seasonNumber;

    @Column(name = "world_name", nullable = false, length = 100)
    private String worldName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Kind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Tier tier;

    /** The player's place (PROFILE) or the tribe's place (CREST). */
    @Column(nullable = false)
    private Integer place;

    @Column(name = "player_name", nullable = false, length = 50)
    private String playerName;

    @Column(name = "tribe_tag", length = 10)
    private String tribeTag;

    @Column(name = "earned_at", nullable = false)
    private Instant earnedAt;
}
