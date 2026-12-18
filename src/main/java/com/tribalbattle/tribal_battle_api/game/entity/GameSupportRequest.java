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

/** A member asking the tribe to defend one of their villages. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_support_request")
public class GameSupportRequest {

    public enum Status {
        OPEN,
        /** Closed by the owner or a leader. */
        CLOSED,
        /** No attack came in for a while after the last one landed. */
        RESOLVED,
        /** The village changed hands or the owner left the tribe. */
        STALE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tribe_id", nullable = false)
    private UUID tribeId;

    @Column(name = "player_id", nullable = false)
    private UUID playerId;

    @Column(name = "village_id", nullable = false)
    private UUID villageId;

    @Column(length = 200)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private Status status;

    @Column(name = "closed_by", length = 60)
    private String closedBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    /** Arrival of the latest attack seen coming at the village while the request was open. */
    @Column(name = "last_attack_at")
    private Instant lastAttackAt;
}
