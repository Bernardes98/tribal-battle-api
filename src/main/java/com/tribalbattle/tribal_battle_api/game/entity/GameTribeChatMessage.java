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

/** A line of the tribe chat. Without a player it is a system line (someone joined, a village was taken...). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_tribe_chat")
public class GameTribeChatMessage {

    /** Increasing number: clients ask for what came after the last one they have. */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tribe_id", nullable = false)
    private UUID tribeId;

    @Column(name = "player_id")
    private UUID playerId;

    @Column(nullable = false, length = 500)
    private String body;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** A report shared with this line, or null. */
    @Column(name = "shared_report_id")
    private UUID sharedReportId;

    /** The line this one answers, quoted above it; null = none. */
    @Column(name = "quote_id")
    private Long quoteId;
}
