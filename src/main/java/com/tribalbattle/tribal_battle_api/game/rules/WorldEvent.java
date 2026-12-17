package com.tribalbattle.tribal_battle_api.game.rules;

import java.time.Duration;
import java.time.Instant;

/**
 * Timed world events. They follow a fixed calendar counted from the world's creation:
 * each cycle starts with one event, then a quiet pause, and the kinds take turns.
 */
public enum WorldEvent {
    LOOT_MOON("Lua de Saque", "Tropas carregam 50% a mais de saque.", 1.5),
    MASONS_FESTIVAL("Festa dos Pedreiros", "Construções ficam 25% mais rápidas.", 1.25),
    WAR_DRUMS("Tambores de Guerra", "Recrutamento fica 25% mais rápido.", 1.25);

    public static final Duration DURATION = Duration.ofHours(24);
    public static final Duration CYCLE = Duration.ofHours(48);

    private final String label;
    private final String description;
    private final double factor;

    WorldEvent(String label, String description, double factor) {
        this.label = label;
        this.description = description;
        this.factor = factor;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public double factor() {
        return factor;
    }

    /** One scheduled occurrence of an event. */
    public record Occurrence(WorldEvent kind, Instant startsAt, Instant endsAt) {
        public boolean activeAt(Instant at) {
            return !at.isBefore(startsAt) && at.isBefore(endsAt);
        }
    }

    /** The occurrence of cycle {@code index} of a world created at {@code origin}. */
    public static Occurrence occurrence(Instant origin, long index) {
        Instant start = origin.plus(CYCLE.multipliedBy(index));
        return new Occurrence(values()[(int) Math.floorMod(index, values().length)], start, start.plus(DURATION));
    }

    private static long cycleIndex(Instant origin, Instant at) {
        return Math.floorDiv(Duration.between(origin, at).toMillis(), CYCLE.toMillis());
    }

    /** The event running at {@code at}, or null during a pause. */
    public static Occurrence activeAt(Instant origin, Instant at) {
        if (at.isBefore(origin)) {
            return null;
        }
        Occurrence current = occurrence(origin, cycleIndex(origin, at));
        return current.activeAt(at) ? current : null;
    }

    /** The first event starting after {@code at}. */
    public static Occurrence nextAfter(Instant origin, Instant at) {
        long index = at.isBefore(origin) ? 0 : cycleIndex(origin, at) + 1;
        return occurrence(origin, index);
    }

    /** Multiplier of this kind at {@code at}: its factor while active, otherwise 1. */
    public static double factor(WorldEvent kind, Instant origin, Instant at) {
        Occurrence active = activeAt(origin, at);
        return active != null && active.kind() == kind ? kind.factor() : 1.0;
    }
}
