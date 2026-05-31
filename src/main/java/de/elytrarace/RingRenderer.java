package de.elytrarace;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

final class RingRenderer {
    private RingRenderer() {
    }

    static void drawArena(JavaPlugin plugin, Arena arena) {
        drawStartRing(plugin, arena);
        for (RaceRing ring : arena.rings()) {
            Particle.DustOptions dust = ring.type() == RingType.FINISH
                    ? new Particle.DustOptions(org.bukkit.Color.YELLOW, 1.35f)
                    : new Particle.DustOptions(org.bukkit.Color.LIME, 1.15f);
            drawParticleCircle(plugin, ring.location(), ring.radius(), dust);
        }
    }

    private static void drawStartRing(JavaPlugin plugin, Arena arena) {
        Location start = arena.start();
        if (start == null) {
            return;
        }

        double radius = plugin.getConfig().getDouble("start-ring-radius", plugin.getConfig().getDouble("default-ring-radius", 3.0));
        Particle.DustOptions dust = new Particle.DustOptions(org.bukkit.Color.ORANGE, 1.25f);
        drawParticleCircle(plugin, start, radius, dust);
    }

    private static void drawParticleCircle(JavaPlugin plugin, Location center, double radius, Particle.DustOptions dust) {
        World world = center.getWorld();
        int points = plugin.getConfig().getInt("particle-density", 56);
        Vector normal = center.getDirection().normalize();
        Vector up = Math.abs(normal.getY()) > 0.95 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
        Vector axisA = normal.clone().crossProduct(up).normalize();
        Vector axisB = normal.clone().crossProduct(axisA).normalize();

        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0 * i) / points;
            Vector offset = axisA.clone().multiply(Math.cos(angle) * radius)
                    .add(axisB.clone().multiply(Math.sin(angle) * radius));
            Location point = center.clone().add(offset);
            world.spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, dust);
        }
    }
}
