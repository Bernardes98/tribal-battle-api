package com.tribalbattle.tribal_battle_api.game.rules;

/**
 * Recruitment queues. Each queue is served by one building and runs
 * independently of the others.
 */
public enum QueueType {
    INFANTRY(BuildingType.BARRACKS),
    CAVALRY(BuildingType.STABLE),
    SIEGE(BuildingType.WORKSHOP),
    COURT(BuildingType.COURT),
    SHRINE(BuildingType.SHRINE);

    private final BuildingType building;

    QueueType(BuildingType building) {
        this.building = building;
    }

    public BuildingType building() {
        return building;
    }
}
