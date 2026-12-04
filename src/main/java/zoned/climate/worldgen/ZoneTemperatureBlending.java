package zoned.climate.worldgen;

import zoned.climate.config.ZonedClimateConfig;

/**
 * Preserves a large-scale sweeping wave shape while bending the border in 2D across
 * multiple randomized coastline octaves so there is no linear edge on the ground.
 */
public final class ZoneTemperatureBlending {
    private ZoneTemperatureBlending() {
    }

    /**
     * Returns a 2D-bent Z-axis warp offset (in blocks) scaled to {@code bandThickness}.
     */
    public static double warpZ(double blockX, double blockZ, double bandThickness, double localNoise) {
        ZonedClimateConfig config = ZonedClimateConfig.get();
        double safeThickness = Math.max(16.0, bandThickness);
        double curvature = config.getBorderCurvature();
        double roughness = config.getBorderRoughness();

        // Multi-octave isotropic 2D coastline bending in BOTH X and Z so the border twists
        // and hooks sideways in 2D instead of behaving like a single-valued line Z = f(X).
        double bendX = sampleCoastlineFbm(blockX, blockZ, safeThickness, 0x243F6A8885A308D3L) * roughness;
        double bendZ = sampleCoastlineFbm(blockX + 131.7, blockZ - 89.3, safeThickness, 0x94D049BB133111EBL) * roughness;

        double evalX = blockX + bendX;
        double evalZ = blockZ + bendZ;

        // Large-scale wave shape visible from high altitude / world map (~2.3x band thickness)
        double macroWave = fbm2D(evalX / (safeThickness * 2.3), evalZ / (safeThickness * 2.3), 0x9E3779B97F4A7C15L)
                * (safeThickness * 0.44 * curvature);

        // Secondary medium wave (~0.95x band thickness)
        double mediumWave = fbm2D(evalX / (safeThickness * 0.95) + 17.3, evalZ / (safeThickness * 0.95) - 9.1, 0xBF58476D1CE4E5B9L)
                * (safeThickness * 0.16 * curvature);

        // Local world temperature noise pockets
        double clampedNoise = Math.clamp(localNoise, -1.0, 1.0);
        double noisePocket = clampedNoise * (safeThickness * 0.10 * Math.max(0.25, curvature));

        return macroWave + mediumWave + bendZ + noisePocket;
    }

    /**
     * Multi-octave 2D FBM in [-1.0, 1.0] used to feather/dither the border at ground scale
     * so transitions dissolve into natural interlocking patches instead of a crisp line.
     */
    public static double sampleBorderBreakup(double blockX, double blockZ, double bandThickness) {
        double safeThickness = Math.max(16.0, bandThickness);
        double s0 = Math.clamp(safeThickness * 0.16, 48.0, 220.0);
        double s1 = s0 * 0.5;
        double s2 = s0 * 0.25;

        double n0 = valueNoise2D(blockX / s0 + 3.1, blockZ / s0 - 7.4, 0x6C8E9CF570932BD5L);
        double n1 = valueNoise2D(blockX / s1 - 14.8, blockZ / s1 + 19.2, 0xD1B54A32D165778FL) * 0.55;
        double n2 = valueNoise2D(blockX / s2 + 27.6, blockZ / s2 - 31.9, 0x369DEA0F31A53F85L) * 0.30;
        return (n0 + n1 + n2) / 1.85;
    }

    /**
     * Returns a signed island field in [-1.0, 1.0] used to scatter frequent small climate islands
     * close to both sides of a zone border like a spray-can brush.
     */
    public static double sampleIslandField(double blockX, double blockZ, double bandThickness) {
        double safeThickness = Math.max(16.0, bandThickness);
        double islandScale = Math.clamp(safeThickness * 0.06, 26.0, 88.0);

        double warpX = valueNoise2D(blockX / (islandScale * 1.7), blockZ / (islandScale * 1.7), 0x7F4A7C159E3779B9L) * (islandScale * 0.42);
        double warpZ = valueNoise2D(blockX / (islandScale * 1.7) + 19.1, blockZ / (islandScale * 1.7) - 27.4, 0x1CE4E5B9BF58476DL) * (islandScale * 0.42);

        double spot = valueNoise2D((blockX + warpX) / islandScale, (blockZ + warpZ) / islandScale, 0x517CC1B727220A95L);
        double cluster = valueNoise2D(blockX / (islandScale * 3.0) - 8.3, blockZ / (islandScale * 3.0) + 12.7, 0x2545F4914F6CDD1DL);

        return Math.clamp(spot * 0.82 + cluster * 0.18, -1.0, 1.0);
    }

    /**
     * Kept for callers passing quart coordinates and raw noise.
     */
    public static int offset(int quartX, double noise) {
        double warpBlocks = warpZ(quartX * 4.0, 0.0, ZonedClimateConfig.get().getZoneThickness(), noise);
        return (int) Math.round(warpBlocks / 4.0);
    }

    /**
     * Smooth 2D value-noise helper in [-1.0, 1.0] for continuous local biome jitter.
     */
    public static double sampleDetailNoise2D(double blockX, double blockZ, double scaleBlocks) {
        double scale = Math.max(16.0, scaleBlocks);
        double n0 = valueNoise2D(blockX / scale + 5.7, blockZ / scale - 11.3, 0x517CC1B727220A95L);
        double n1 = valueNoise2D(blockX / (scale * 0.45) - 18.2, blockZ / (scale * 0.45) + 9.4, 0xA24BAED4963EE407L) * 0.55;
        double n2 = valueNoise2D(blockX / (scale * 0.2) + 31.5, blockZ / (scale * 0.2) - 24.8, 0x369DEA0F31A53F85L) * 0.30;
        return (n0 + n1 + n2) / 1.85;
    }

    private static double sampleCoastlineFbm(double blockX, double blockZ, double bandThickness, long seed) {
        double s0 = Math.max(48.0, bandThickness * 0.50);
        double s1 = Math.max(32.0, bandThickness * 0.23);
        double s2 = Math.max(20.0, bandThickness * 0.105);
        double s3 = Math.clamp(bandThickness * 0.045, 16.0, 64.0);

        double d0 = valueNoise2D(blockX / s0, blockZ / s0, seed) * (bandThickness * 0.17);
        double d1 = valueNoise2D(blockX / s1 + 11.3, blockZ / s1 - 5.7, seed ^ 0x9E3779B97F4A7C15L) * (bandThickness * 0.085);
        double d2 = valueNoise2D(blockX / s2 - 23.1, blockZ / s2 + 17.9, seed ^ 0xBF58476D1CE4E5B9L) * (bandThickness * 0.042);
        double d3 = valueNoise2D(blockX / s3 + 37.7, blockZ / s3 - 41.3, seed ^ 0x6C8E9CF570932BD5L) * (s3 * 0.45);
        return d0 + d1 + d2 + d3;
    }

    private static double fbm2D(double x, double z, long seed) {
        double n0 = valueNoise2D(x, z, seed);
        double n1 = valueNoise2D(x * 2.03 + 13.7, z * 2.03 - 7.9, seed ^ 0xA24BAED4963EE407L) * 0.5;
        return (n0 + n1) / 1.5;
    }

    private static double valueNoise2D(double x, double z, long seed) {
        int x0 = (int) Math.floor(x);
        int z0 = (int) Math.floor(z);
        int x1 = x0 + 1;
        int z1 = z0 + 1;

        double tx = quintic(x - x0);
        double tz = quintic(z - z0);

        double v00 = hashToUnit(x0, z0, seed);
        double v10 = hashToUnit(x1, z0, seed);
        double v01 = hashToUnit(x0, z1, seed);
        double v11 = hashToUnit(x1, z1, seed);

        double nx0 = v00 + (v10 - v00) * tx;
        double nx1 = v01 + (v11 - v01) * tx;
        return nx0 + (nx1 - nx0) * tz;
    }

    private static double quintic(double t) {
        return t * t * t * (t * (t * 6.0 - 15.0) + 10.0);
    }

    private static double hashToUnit(int x, int z, long seed) {
        long h = seed;
        h ^= x * 0x9E3779B97F4A7C15L;
        h ^= z * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= (h >>> 31);
        double unit = ((h >>> 11) * 0x1.0p-53);
        return unit * 2.0 - 1.0;
    }
}
