package de.elytrarace;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.bukkit.Location;

final class Arena {
    private final String name;
    private Location lobby;
    private Location start;
    private final List<RaceRing> rings;

    Arena(String name, Location lobby, Location start, List<RaceRing> rings) {
        this.name = name;
        this.lobby = lobby;
        this.start = start;
        this.rings = new ArrayList<>(rings);
    }

    String name() {
        return name;
    }

    Location lobby() {
        return cloneOrNull(lobby);
    }

    void lobby(Location lobby) {
        this.lobby = cloneOrNull(lobby);
    }

    Location start() {
        return cloneOrNull(start);
    }

    void start(Location start) {
        this.start = cloneOrNull(start);
    }

    List<RaceRing> rings() {
        return Collections.unmodifiableList(rings);
    }

    void addRing(RaceRing ring) {
        rings.add(ring);
    }

    void clearRings() {
        rings.clear();
    }

    boolean removeLastRing() {
        if (rings.isEmpty()) {
            return false;
        }
        rings.removeLast();
        return true;
    }

    boolean isPlayable() {
        return start != null && !rings.isEmpty() && rings.getLast().type() == RingType.FINISH;
    }

    private static Location cloneOrNull(Location location) {
        return location == null ? null : location.clone();
    }
}
