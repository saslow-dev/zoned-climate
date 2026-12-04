package zoned.climate.worldgen;

import net.minecraft.world.level.biome.Climate;
import zoned.climate.config.ZonedClimateConfig;

public final class TemperatureMixer {
    private TemperatureMixer() {
    }

    public static float sample(
            int quartX,
            int quartY,
            int quartZ,
            Climate.Sampler sampler
    ) {
        float rawNoise = TemperatureNoise.sample(quartX, quartY, quartZ, sampler);
        float zoneWeight = (float) ZonedClimateConfig.get().getZoneBlendStrength();
        float noiseWeight = 1.0F - zoneWeight;

        float zoneTemp = TemperatureZones.sampleBlock(quartX * 4.0, quartZ * 4.0, rawNoise);
        float temperature = zoneTemp * zoneWeight + rawNoise * noiseWeight;
        return Math.clamp(temperature, -1.0F, 1.0F);
    }
}
