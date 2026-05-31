package de.elytrarace;

import java.util.HashSet;
import java.util.Random;
import java.util.List;
import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.Vector;

final class AutoCourseGenerator {
    private static final int SAFE_MAX_Y = 300;

    private AutoCourseGenerator() {
    }

    static int generate(Arena arena, CourseDifficulty difficulty, int length, GeneratedCourseRegistry registry) {
        Location start = arena.start();
        if (start == null) {
            return 0;
        }

        arena.clearRings();
        int minY = start.getWorld().getMinHeight() + 12;
        int maxY = Math.min(SAFE_MAX_Y, start.getWorld().getMaxHeight() - 20);
        List<Location> placedBlocks = new java.util.ArrayList<>();

        Random random = new Random(arena.name().toLowerCase().hashCode() * 31L + length + difficulty.ordinal());
        Vector direction = start.getDirection().normalize();
        Vector position = start.toVector();
        double traveled = 0.0;
        int index = 0;

        drawRing(start, difficulty.radius() + 0.4, Material.ORANGE_CONCRETE, placedBlocks);

        while (traveled + difficulty.spacing() < length) {
            direction = bend(direction, random, difficulty);
            position = position.add(direction.clone().multiply(difficulty.spacing()));
            if (position.getY() > maxY) {
                position.setY(maxY);
                direction.setY(Math.min(direction.getY(), -0.08)).normalize();
            } else if (position.getY() < minY) {
                position.setY(minY);
                direction.setY(Math.max(direction.getY(), 0.08)).normalize();
            }
            traveled += difficulty.spacing();
            index++;

            Location ringLocation = position.toLocation(start.getWorld());
            ringLocation.setDirection(direction);
            boolean finish = traveled + difficulty.spacing() >= length;
            Material material = finish ? Material.YELLOW_CONCRETE : materialFor(index, difficulty);
            drawRing(ringLocation, difficulty.radius(), material, placedBlocks);
            arena.addRing(new RaceRing(finish ? RingType.FINISH : RingType.CHECKPOINT, ringLocation, difficulty.radius()));
        }

        if (arena.rings().isEmpty() || arena.rings().getLast().type() != RingType.FINISH) {
            direction = bend(direction, random, difficulty);
            position = position.add(direction.clone().multiply(difficulty.spacing()));
            if (position.getY() > maxY) {
                position.setY(maxY);
            } else if (position.getY() < minY) {
                position.setY(minY);
            }
            Location finishLocation = position.toLocation(start.getWorld());
            finishLocation.setDirection(direction);
            drawRing(finishLocation, difficulty.radius(), Material.YELLOW_CONCRETE, placedBlocks);
            arena.addRing(new RaceRing(RingType.FINISH, finishLocation, difficulty.radius()));
            index++;
        }

        registry.store(arena.name(), placedBlocks);
        return index;
    }

    private static Vector bend(Vector direction, Random random, CourseDifficulty difficulty) {
        Vector up = Math.abs(direction.getY()) > 0.92 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
        Vector right = direction.clone().crossProduct(up).normalize();
        Vector vertical = right.clone().crossProduct(direction).normalize();

        double side = (random.nextDouble() * 2.0 - 1.0) * difficulty.turnStrength();
        double lift = (random.nextDouble() * 2.0 - 0.7) * difficulty.pitchStrength();
        Vector next = direction.clone()
                .add(right.multiply(side))
                .add(vertical.multiply(lift));

        if (next.getY() > 0.55) {
            next.setY(0.55);
        }
        if (next.getY() < -0.45) {
            next.setY(-0.45);
        }
        return next.normalize();
    }

    private static Material materialFor(int index, CourseDifficulty difficulty) {
        if (difficulty == CourseDifficulty.HARD && index % 4 == 0) {
            return Material.BLUE_CONCRETE;
        }
        if (difficulty == CourseDifficulty.EASY) {
            return Material.LIME_CONCRETE;
        }
        return Material.LIGHT_BLUE_CONCRETE;
    }

    private static void drawRing(Location center, double radius, Material material, List<Location> placedBlocks) {
        World world = center.getWorld();
        center.getChunk().load();
        Vector normal = center.getDirection().normalize();
        Vector up = Math.abs(normal.getY()) > 0.95 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
        Vector axisA = normal.clone().crossProduct(up).normalize();
        Vector axisB = normal.clone().crossProduct(axisA).normalize();
        int points = Math.max(48, (int) Math.ceil(radius * 18.0));
        Set<Block> blocks = new HashSet<>();

        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0 * i) / points;
            Vector radial = axisA.clone().multiply(Math.cos(angle)).add(axisB.clone().multiply(Math.sin(angle))).normalize();

            for (double thickness = -0.7; thickness <= 0.7; thickness += 0.7) {
                Vector offset = radial.clone().multiply(radius + thickness);
                Location point = center.clone().add(offset);
                blocks.add(world.getBlockAt(point));
                blocks.add(world.getBlockAt(point.clone().add(normal.clone().multiply(0.55))));
                blocks.add(world.getBlockAt(point.clone().subtract(normal.clone().multiply(0.55))));
            }
        }

        for (Block block : blocks) {
            block.setType(material, false);
            placedBlocks.add(block.getLocation());
        }
    }
}
