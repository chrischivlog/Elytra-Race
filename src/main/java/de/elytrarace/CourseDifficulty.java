package de.elytrarace;

enum CourseDifficulty {
    EASY(62.0, 15.0, 0.16, 0.08),
    NORMAL(52.0, 12.0, 0.30, 0.14),
    HARD(44.0, 10.0, 0.48, 0.22);

    private final double spacing;
    private final double radius;
    private final double turnStrength;
    private final double pitchStrength;

    CourseDifficulty(double spacing, double radius, double turnStrength, double pitchStrength) {
        this.spacing = spacing;
        this.radius = radius;
        this.turnStrength = turnStrength;
        this.pitchStrength = pitchStrength;
    }

    double spacing() {
        return spacing;
    }

    double radius() {
        return radius;
    }

    double turnStrength() {
        return turnStrength;
    }

    double pitchStrength() {
        return pitchStrength;
    }

    static CourseDifficulty fromInput(String input) {
        for (CourseDifficulty difficulty : values()) {
            if (difficulty.name().equalsIgnoreCase(input)) {
                return difficulty;
            }
        }
        return NORMAL;
    }
}
