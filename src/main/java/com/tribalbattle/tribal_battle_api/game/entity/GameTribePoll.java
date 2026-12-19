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

/** A question the tribe votes on. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_tribe_poll")
public class GameTribePoll {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tribe_id", nullable = false)
    private UUID tribeId;

    @Column(nullable = false, length = 200)
    private String question;

    @Column(name = "created_by_id", nullable = false)
    private UUID createdById;

    @Column(name = "created_by_name", nullable = false, length = 50)
    private String createdByName;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** When it closes by itself; null keeps it open until someone closes it. */
    @Column(name = "closes_at")
    private Instant closesAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    /** Members may pick more than one option. */
    @Column(nullable = false)
    private boolean multiple;

    /** Only the counts are shown, never who voted for what. */
    @Column(nullable = false)
    private boolean secret;

    public boolean isOpen(Instant now) {
        return closedAt == null && (closesAt == null || closesAt.isAfter(now));
    }

    /** When it stopped taking votes, or null while open. */
    public Instant endedAt(Instant now) {
        if (closedAt != null) {
            return closedAt;
        }
        return closesAt != null && !closesAt.isAfter(now) ? closesAt : null;
    }
}
