package zoned.climate.worldgen;

import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

public final class CustomTemperatureNoise {

    // Scaling the vanilla noise
    public static final double SCALE = 1 - CustomTemperature.SCALE;
    public static final double BORDER_NOISE_SCALE = 100.0;
    public static final double SINE_BLEND_SCALE = 50.0;

    private CustomTemperatureNoise() {
    }

    public static float sample(
            int quartX,
            int quartY,
            int quartZ,
            Climate.Sampler sampler
    ) {

        // Converting quart coordinates to block coordinates
        int blockX = QuartPos.toBlock(quartX);
        int blockY = QuartPos.toBlock(quartY);
        int blockZ = QuartPos.toBlock(quartZ);

        // Creating a point where the vanilla noise will be sampled
        DensityFunction.SinglePointContext context =
                new DensityFunction.SinglePointContext(
                        blockX,
                        blockY,
                        blockZ
                );

        // Getting the original vanilla temperature noise
        double noise = sampler.temperature().compute(context);
        // Makes border less straight
        double borderSin0 = Math.sin(quartX * 0.005);
        double borderSin1 = Math.sin(quartX * 0.003) * 0.5;
        double borderSin2 = Math.sin(quartX * 0.009) * 0.25;
        double borderSin3 = -Math.sin(quartX * 0.05);
        double borderSin4 = -Math.sin(quartX * 0.03);
        double borderSin5 = Math.sin(quartX * 0.01) * -0.05;
        double borderSin6 = Math.sin(quartX * 0.02) * -0.07;
        int borderOffsetZ = (int) (noise * BORDER_NOISE_SCALE * borderSin0);
        int sineOffsetZ0 = (int) (noise * borderSin0 * SINE_BLEND_SCALE);
        int sineOffsetZ1 = (int) (noise * borderSin1 * SINE_BLEND_SCALE);
        int sineOffsetZ2 = (int) (noise * borderSin2 * SINE_BLEND_SCALE);
        int sineOffsetZ3 = (int) (noise * borderSin3 * SINE_BLEND_SCALE);
        int sineOffsetZ4 = (int) (noise * borderSin4 * SINE_BLEND_SCALE);
        int sineOffsetZ5 = (int) (noise * borderSin5 * SINE_BLEND_SCALE);
        int sineOffsetZ6 = (int) (noise * borderSin6 * SINE_BLEND_SCALE);

        // Getting main sine-like temperature pattern first
        double temperature = CustomTemperature.sample(
                quartZ + borderOffsetZ + sineOffsetZ0 + sineOffsetZ1 + sineOffsetZ2 + sineOffsetZ3 + sineOffsetZ4 + sineOffsetZ5 + sineOffsetZ6);



        // Making noise smaller so it does not destroy the main pattern
        noise *= SCALE;

        // Adding noise to main temperature
        temperature += noise;
//        temperature /= 3;

        temperature = Math.clamp(temperature, -1.0, 1.0);

        return (float) temperature;
    }
}