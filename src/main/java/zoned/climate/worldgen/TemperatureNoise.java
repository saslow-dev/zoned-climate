package zoned.climate.worldgen;

import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;

public final class TemperatureNoise {
    private TemperatureNoise() {
    }

    public static float sample(
            int quartX,
            int quartY,
            int quartZ,
            Climate.Sampler sampler
    ) {
        int blockX = QuartPos.toBlock(quartX);
        int blockY = QuartPos.toBlock(quartY);
        int blockZ = QuartPos.toBlock(quartZ);

        DensityFunction.SinglePointContext context =
                new DensityFunction.SinglePointContext(blockX, blockY, blockZ);

        return (float) sampler.temperature().compute(context);
    }
}
