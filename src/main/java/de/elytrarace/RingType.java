package de.elytrarace;

enum RingType {
    CHECKPOINT,
    FINISH;

    static RingType fromInput(String input) {
        if (input.equalsIgnoreCase("finish") || input.equalsIgnoreCase("ziel") || input.equalsIgnoreCase("end")) {
            return FINISH;
        }
        return CHECKPOINT;
    }
}
