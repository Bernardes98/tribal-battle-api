package com.tribalbattle.tribal_battle_api.push;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PushSettingsRepository extends JpaRepository<PushSettings, UUID> {
}
