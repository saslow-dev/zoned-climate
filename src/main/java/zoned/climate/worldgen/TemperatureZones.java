package zoned.climate.worldgen;

import zoned.climate.config.ZonedClimateConfig;

// Calculates temperature for the climate zones along a 2D domain-warped Z axis.
// Zones cycle smoothly: normal -> warm -> hot -> warm -> normal -> cool -> cold -> cool -> normal -> ...
public final class TemperatureZones {
    public enum ClimateBand {
        COLD,
        COOL,
        NORMAL,
        WARM,
        HOT
    }

    // Target temperature values for the 5 zone types (calibrated for default blend strength 0.72
    // to align with vanilla OverworldBiomeBuilder temperature spans: cold, cool, normal, warm, hot).
    public static final double COLD = -0.95;
    public static final double COOL = -0.42;
    public static final double NORMAL = 0.03;
    public static final double WARM = 0.52;
    public static final double HOT = 1.00;

    private static final double[] LEVELS = {
            NORMAL,
            WARM,
            HOT,
            WARM,
            NORMAL,
            COOL,
            COLD,
            COOL
    };

    private TemperatureZones() {
    }

    public static float sample(int quartZ) {
        return sampleBlock(0.0, quartZ * 4.0, 0.0);
    }

    public static float sampleBlock(double blockZ) {
        return sampleBlock(0.0, blockZ, 0.0);
    }

    public static float sampleBlock(double blockX, double blockZ, double localNoise) {
        ZonedClimateConfig config = ZonedClimateConfig.get();
        double bandThickness = config.getZoneThickness();
        double plateau = config.getZonePlateau();
        double warpedZ = blockZ + ZoneTemperatureBlending.warpZ(blockX, blockZ, bandThickness, localNoise);

        // Center z = 0 inside the starting normal zone plateau.
        double z = warpedZ + bandThickness * (plateau * 0.5);
        double cycle = bandThickness * LEVELS.length;

        // Math.floor keeps negative coordinates consistent with positive coordinates.
        double position = z - Math.floor(z / cycle) * cycle;

        int segment = Math.floorMod((int) Math.floor(position / bandThickness), LEVELS.length);
        double local = (position - Math.floor(position / bandThickness) * bandThickness) / bandThickness;

        double current = LEVELS[segment];
        double next = LEVELS[(segment + 1) % LEVELS.length];

        double temperature;
        double transitionProgress;
        if (local < plateau || plateau >= 0.999) {
            temperature = current;
            transitionProgress = 0.0;
        } else {
            double transition = 1.0 - plateau;
            double rawProgress = Math.clamp((local - plateau) / transition, 0.0, 1.0);

            // Ground-scale irregular breakup across the transition so there is no clean drawn line on the ground.
            double roughness = config.getBorderRoughness();
            if (roughness > 0.0) {
                double edgeEnv = Math.sin(Math.PI * rawProgress);
                double breakup = ZoneTemperatureBlending.sampleBorderBreakup(blockX, blockZ, bandThickness)
                        * 0.24 * Math.min(roughness, 1.8) * edgeEnv;
                transitionProgress = Math.clamp(rawProgress + breakup, 0.0, 1.0);
            } else {
                transitionProgress = rawProgress;
            }

            temperature = quinticStep(current, next, transitionProgress);
        }

        // Spray-can border islands: frequent small pockets scattered close to their own parent zone.
        double islandChance = config.getSprayIslandChance();
        if (islandChance > 0.0 && transitionProgress > 0.12 && transitionProgress < 0.88) {
            double spray = ZoneTemperatureBlending.sampleIslandField(blockX, blockZ, bandThickness);
            double threshold = 0.50 - 0.34 * islandChance;

            // Forward islands of 'next' cluster close to 'next' (ahead of the midpoint border).
            double forwardWeight = bellWeight(transitionProgress, 0.12, 0.54);
            // Trailing islands of 'current' cluster close to 'current' (just past the midpoint border).
            double backwardWeight = bellWeight(transitionProgress, 0.46, 0.88);

            if (spray > threshold && forwardWeight > 0.0) {
                double islandMask = smoothRange(threshold, threshold + 0.12, spray) * forwardWeight;
                temperature = temperature + (next - temperature) * islandMask;
            } else if (spray < -threshold && backwardWeight > 0.0) {
                double islandMask = smoothRange(threshold, threshold + 0.12, -spray) * backwardWeight;
                temperature = temperature + (current - temperature) * islandMask;
            }
        }

        return (float) temperature;
    }

    public static ClimateBand classify(double zoneTemperature) {
        if (zoneTemperature < -0.66) {
            return ClimateBand.COLD;
        }
        if (zoneTemperature < -0.17) {
            return ClimateBand.COOL;
        }
        if (zoneTemperature < 0.27) {
            return ClimateBand.NORMAL;
        }
        if (zoneTemperature < 0.74) {
            return ClimateBand.WARM;
        }
        return ClimateBand.HOT;
    }

    private static double quinticStep(double from, double to, double t) {
        double s = t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
        return from + (to - from) * s;
    }

    private static double smoothRange(double edge0, double edge1, double x) {
        double t = Math.clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    private static double bellWeight(double x, double start, double end) {
        if (x <= start || x >= end) {
            return 0.0;
        }
        double u = (x - start) / (end - start);
        return Math.sin(Math.PI * u);
    }
}
