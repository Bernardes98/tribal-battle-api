package com.tribalbattle.tribal_battle_api.push;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/** Which notifications a player wants. A missing row means all of them. */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "app_push_settings")
public class PushSettings {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Builder.Default
    @Column(nullable = false)
    private Boolean attacks = true;

    @Builder.Default
    @Column(nullable = false)
    private Boolean builds = true;

    @Builder.Default
    @Column(nullable = false)
    private Boolean recruits = true;

    @Builder.Default
    @Column(nullable = false)
    private Boolean messages = true;

    @Builder.Default
    @Column(nullable = false)
    private Boolean support = true;

    public boolean wants(PushKind kind) {
        return switch (kind) {
            case ATTACK -> attacks;
            case BUILD -> builds;
            case RECRUIT -> recruits;
            case MESSAGE -> messages;
            case SUPPORT -> support;
            case TEST -> true;
        };
    }
}
