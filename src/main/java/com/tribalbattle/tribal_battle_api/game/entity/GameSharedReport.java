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

/**
 * A copy of a report a member shared with their tribe. It is a copy so it stays readable when the
 * owner deletes the original or leaves the tribe.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_shared_report")
public class GameSharedReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tribe_id", nullable = false)
    private UUID tribeId;

    @Column(name = "shared_by")
    private UUID sharedBy;

    @Column(name = "source_report_id", nullable = false)
    private UUID sourceReportId;

    @Column(nullable = false, length = 30)
    private String kind;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Column(name = "event_at", nullable = false)
    private Instant eventAt;

    @Column(name = "shared_at", nullable = false)
    private Instant sharedAt;
}
