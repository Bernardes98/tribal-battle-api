package com.tribalbattle.tribal_battle_api.ops;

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

/** One kind of error seen in players' browsers; the same error again only bumps the count. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "client_error")
public class ClientError {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 64, unique = true)
    private String fingerprint;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(length = 4000)
    private String stack;

    @Column(length = 500)
    private String url;

    @Column(name = "user_agent", length = 300)
    private String userAgent;

    @Column(name = "release_tag", length = 40)
    private String releaseTag;

    @Column(nullable = false, length = 20)
    private String kind;

    @Column(nullable = false)
    private Long occurrences;

    @Column(name = "affected_users", nullable = false)
    private Integer affectedUsers;

    @Column(name = "last_user_id")
    private UUID lastUserId;

    @Column(name = "first_seen", nullable = false)
    private Instant firstSeen;

    @Column(name = "last_seen", nullable = false)
    private Instant lastSeen;

    @Column(name = "resolved_at")
    private Instant resolvedAt;
}
