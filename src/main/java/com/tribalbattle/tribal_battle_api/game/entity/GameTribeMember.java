package com.tribalbattle.tribal_battle_api.game.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A player belongs to at most one tribe: the player id is the key. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_tribe_member")
public class GameTribeMember {

    public enum Role {
        FOUNDER,
        LEADER,
        MEMBER
    }

    @Id
    @Column(name = "player_id")
    private UUID playerId;

    @Column(name = "tribe_id", nullable = false)
    private UUID tribeId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    /** Last tribe chat line this member has seen. */
    @Builder.Default
    @Column(name = "chat_read_id", nullable = false)
    private long chatReadId = 0;

    /** Resources this member has given to the tribe treasury. */
    @Builder.Default
    @Column(nullable = false)
    private long donated = 0;

    /** The cargo the founder gave this member, if any. */
    @Column(name = "cargo_id")
    private UUID cargoId;

    public boolean canManage() {
        return role == Role.FOUNDER || role == Role.LEADER;
    }
}
