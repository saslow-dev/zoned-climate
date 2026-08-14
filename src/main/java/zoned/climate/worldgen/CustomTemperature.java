package zoned.climate.worldgen;

// Calculates temperature for the climate zones.
// Zones go like this: normal -> warm -> hot -> warm -> normal -> cool -> cold -> cool -> normal -> ...
public final class CustomTemperature {
    // Full distance of one complete temperature cycle
    public static final double PERIOD = 3500.0;
    public static final double OFFSET = 0.0;
    // Keep some room for adding vanilla noise so there is room for it left
    public static final double SCALE = 0.8;
    // How much of each zone should stay at the same temperature
    // 0.5 means half of the zone is a plateau and half is the transition
    public static final double PLATEAU = 0.3;

    private CustomTemperature() {
    }

    public static float sample(int quartZ) {
        // Convert quart coordinates to block coordinates
        // PERIOD is added here so that negative z works the same way as positive z
        double z = quartZ * 4.0 + OFFSET + PERIOD * 1.5;

        double[] levels = {
                0.0,
                0.2,
                -0.6,
                -1.0,
                -0.6,
                0.2,
                0.0,
                0.2,
                0.6,
                1.0,
                0.6,
                0.2
        };

        // There are 4 zones between two normal zones
        double step = PERIOD / 4.0;

        // The whole pattern contains 8 parts
        double cycle = step * levels.length;

        // Get the position inside the current cycle
        // Math.floor is used so negative coordinates also work correctly
        double position =
                z - Math.floor(z / cycle) * cycle;

        // Find which temperature zone we are currently in
        int segment =
                (int) Math.floor(position / step);

        // Get position inside this zone from 0.0 to 1.0
        double local =
                (position - segment * step) / step;

        // Temperature of the current zone
        double current = levels[segment];

        // Temperature of the next zone
        double next =
                levels[(segment + 1) % levels.length];

        // The rest of the zone is used for the transition
        double transition = 1.0 - PLATEAU;

        // Until this position we keep the current temperature
        double transitionStart = PLATEAU;

        double temperature;

        if (local < transitionStart) {

            // Keeping the temperature constant on the plateau
            temperature = current;

        } else {

            // Calculating how far we are in the transition
            double t =
                    (local - transitionStart)
                            / transition;

            // Making sure that t stays between 0 and 1
            t = Math.clamp(t, 0.0, 1.0);

            // Smoothly moving from the current temperature to the next one
            temperature = smoothStep(
                    current,
                    next,
                    t
            );
        }
        temperature *= SCALE;
        return (float) temperature;
    }

    // Makes the transition smoother than linear interpolation
    private static double smoothStep(
            double from,
            double to,
            double t
    ) {
        double s =
                t * t * (3.0 - 2.0 * t);

        return from + (to - from) * s;
    }
}