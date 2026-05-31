package de.elytrarace;

import org.bukkit.Location;
import org.bukkit.util.Vector;

record RaceRing(RingType type, Location location, double radius) {
    Vector normal() {
        return location.getDirection().normalize();
    }
}
