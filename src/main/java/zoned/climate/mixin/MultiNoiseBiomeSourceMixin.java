package zoned.climate.mixin;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import zoned.climate.config.ZonedClimateConfig;
import zoned.climate.worldgen.TemperatureMixer;

@Mixin(MultiNoiseBiomeSource.class)
public class MultiNoiseBiomeSourceMixin {

    @Redirect(
            method = "getNoiseBiome",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/biome/Climate$Sampler;sample(III)Lnet/minecraft/world/level/biome/Climate$TargetPoint;"
            )
    )
    private Climate.TargetPoint replaceTemperature(
            Climate.Sampler sampler,
            int quartX,
            int quartY,
            int quartZ
    ) {
        Climate.TargetPoint original = sampler.sample(quartX, quartY, quartZ);

        if (!ZonedClimateConfig.get().isEnabled()) {
            return original;
        }

        return new Climate.TargetPoint(
                Climate.quantizeCoord(
                        TemperatureMixer.sample(
                                quartX,
                                quartY,
                                quartZ,
                                sampler
                        )
                ),
                original.humidity(),
                original.continentalness(),
                original.erosion(),
                original.depth(),
                original.weirdness()
        );
    }
}
