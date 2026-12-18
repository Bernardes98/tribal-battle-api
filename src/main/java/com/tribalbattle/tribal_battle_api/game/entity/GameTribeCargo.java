package com.tribalbattle.tribal_battle_api.game.entity;

import com.tribalbattle.tribal_battle_api.game.rules.TribePermission;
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
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** A title the founder creates, with what its members may do. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "game_tribe_cargo")
public class GameTribeCargo {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tribe_id", nullable = false)
    private UUID tribeId;

    @Column(nullable = false, length = 30)
    private String name;

    /** Comma-separated {@link TribePermission} names. */
    @Column(nullable = false, length = 200)
    private String permissions;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public Set<TribePermission> permissionSet() {
        Set<TribePermission> set = EnumSet.noneOf(TribePermission.class);
        if (permissions == null || permissions.isBlank()) {
            return set;
        }
        Arrays.stream(permissions.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(name -> {
            try {
                set.add(TribePermission.valueOf(name));
            } catch (IllegalArgumentException ignored) {
                // A permission that no longer exists is simply dropped.
            }
        });
        return set;
    }

    public void setPermissionSet(Set<TribePermission> set) {
        this.permissions = set.stream().sorted().map(Enum::name).collect(Collectors.joining(","));
    }
}
