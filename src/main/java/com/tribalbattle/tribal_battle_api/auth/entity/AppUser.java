package com.tribalbattle.tribal_battle_api.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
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
@Table(name = "app_user")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(
            nullable = false,
            unique = true,
            length = 254
    )
    private String email;

    @Column(
            name = "display_name",
            nullable = false,
            length = 50
    )
    private String displayName;

    @Column(
            name = "password_hash",
            nullable = false,
            length = 60
    )
    private String passwordHash;

    @Column(
            name = "created_at",
            nullable = false,
            updatable = false
    )
    private Instant createdAt;

    @Column(
            name = "updated_at",
            nullable = false
    )
    private Instant updatedAt;

    /** Until when the account may not sign in; null when it is not banned. */
    @Column(name = "banned_until")
    private Instant bannedUntil;

    @Column(name = "ban_reason", length = 200)
    private String banReason;

    /** When the owner confirmed the e-mail; null until then. */
    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    /** Base32 secret of the authenticator app; set while setting up or once enabled. */
    @Column(name = "totp_secret", length = 64)
    private String totpSecret;

    /** When two-step verification was turned on; null when it is off. */
    @Column(name = "totp_enabled_at")
    private Instant totpEnabledAt;

    public boolean isTwoFactorEnabled() {
        return totpEnabledAt != null && totpSecret != null;
    }

    public boolean isBannedAt(Instant now) {
        return bannedUntil != null && bannedUntil.isAfter(now);
    }

    @PrePersist
    public void prePersist() {
        Instant now = Instant.now();

        if (createdAt == null) {
            createdAt = now;
        }

        updatedAt = now;
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = Instant.now();
    }
}
