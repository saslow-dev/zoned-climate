package zoned.climate;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import zoned.climate.config.ZonedClimateConfig;
import zoned.climate.worldgen.TemperatureZones;
import zoned.climate.worldgen.TemperatureZones.ClimateBand;
import zoned.climate.worldgen.ZoneTemperatureBlending;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ModernerBetaCompatibility {
    private ModernerBetaCompatibility() {
    }

    public static boolean isAvailable() {
        return FabricLoader.getInstance().isModLoaded("moderner_beta");
    }

    /**
     * Mixes Moderner Beta's [0.0, 1.0] temperature (used by Beta and PE presets via ClimateMap)
     * with ZonedClimate's curvy climate bands.
     */
    public static double mixBeta(int blockX, int blockZ, double originalBetaTemp) {
        ZonedClimateConfig config = ZonedClimateConfig.get();
        if (!config.isEnabled()) {
            return originalBetaTemp;
        }
        double localNoise = Math.clamp((originalBetaTemp - 0.65) * 2.5, -1.0, 1.0);
        double zoneTemp = TemperatureZones.sampleBlock(blockX, blockZ, localNoise);
        double betaZone = mapZoneToBetaTemp(zoneTemp);
        double blend = config.getZoneBlendStrength();
        double target = betaZone + (originalBetaTemp - 0.65) * 0.18;
        double mixed = originalBetaTemp + (target - originalBetaTemp) * (blend / 0.72);
        if (blend > 0.72) {
            double pureT = (blend - 0.72) / 0.28;
            mixed = target + (betaZone - target) * pureT;
        }
        return Mth.clamp(mixed, 0.0, 1.0);
    }

    /**
     * Mixes Moderner Beta's Voronoi [0.0, 1.0] temperature (used by Beta Vanilla preset).
     */
    public static double mixVoronoi(int blockX, int blockZ, double originalVoronoiTemp) {
        ZonedClimateConfig config = ZonedClimateConfig.get();
        if (!config.isEnabled()) {
            return originalVoronoiTemp;
        }
        double localNoise = Math.clamp((originalVoronoiTemp - 0.65) * 2.5, -1.0, 1.0);
        double zoneTemp = TemperatureZones.sampleBlock(blockX, blockZ, localNoise);
        double voronoiZone = Math.clamp((zoneTemp + 1.0) * 0.4 + 0.1, 0.05, 0.95);
        double blend = config.getZoneBlendStrength();
        double target = voronoiZone + (originalVoronoiTemp - 0.65) * 0.20;
        double mixed = originalVoronoiTemp + (target - originalVoronoiTemp) * (blend / 0.72);
        if (blend > 0.72) {
            double pureT = (blend - 0.72) / 0.28;
            mixed = target + (voronoiZone - target) * pureT;
        }
        return Mth.clamp(mixed, 0.0, 1.0);
    }

    /**
     * Piecewise-linear mapping from ZonedClimate's [-1, 1] scale to Beta ClimateMap's [0, 1] thresholds.
     */
    private static double mapZoneToBetaTemp(double zoneTemp) {
        double[] in = {
                TemperatureZones.COLD,
                TemperatureZones.COOL,
                TemperatureZones.NORMAL,
                TemperatureZones.WARM,
                TemperatureZones.HOT
        };
        double[] out = {
                0.05,  // ice_desert / tundra / taiga
                0.35,  // taiga / tundra
                0.72,  // forest / shrubland / swampland
                0.955, // savanna / shrubland / forest / desert
                0.99   // desert / plains / seasonal_forest / rainforest
        };

        if (zoneTemp <= in[0]) {
            return out[0];
        }
        for (int i = 0; i < in.length - 1; i++) {
            if (zoneTemp <= in[i + 1]) {
                double t = (zoneTemp - in[i]) / (in[i + 1] - in[i]);
                return out[i] + (out[i + 1] - out[i]) * t;
            }
        }
        return out[out.length - 1];
    }

    /**
     * Remaps discrete biomes produced by Moderner Beta's Fractal / Beta-Fractal providers
     * to match the ZonedClimate band at (quartX, quartZ) while preserving coherent biome regions.
     */
    public static Holder<Biome> remapFractalBiome(
            Holder<Biome> original,
            FractalPalette palette,
            int quartX,
            int quartZ
    ) {
        ZonedClimateConfig config = ZonedClimateConfig.get();
        if (!config.isEnabled() || original == null || palette == null) {
            return original;
        }

        double blockX = quartX * 4.0;
        double blockZ = quartZ * 4.0;
        double localNoise = ZoneTemperatureBlending.sampleDetailNoise2D(blockX, blockZ, 160.0);
        double zoneTemp = TemperatureZones.sampleBlock(blockX, blockZ, localNoise);
        double blend = config.getZoneBlendStrength();
        if (blend <= 0.05) {
            return original;
        }
        double noiseFactor = Math.clamp(1.0 - blend, 0.0, 0.6);
        ClimateBand targetBand = TemperatureZones.classify(zoneTemp * (1.0 - noiseFactor) + localNoise * noiseFactor);

        return palette.remap(original, targetBand);
    }

    public static final class FractalPalette {
        private final Map<ClimateBand, List<Holder<Biome>>> landByBand = new EnumMap<>(ClimateBand.class);
        private final Map<ClimateBand, Holder<Biome>> shallowOceans = new EnumMap<>(ClimateBand.class);
        private final Map<ClimateBand, Holder<Biome>> deepOceans = new EnumMap<>(ClimateBand.class);
        private final Holder<Biome> normalRiver;
        private final Holder<Biome> frozenRiver;
        private final Holder<Biome> normalBeach;
        private final Holder<Biome> snowyBeach;

        public FractalPalette(Set<Holder<Biome>> allBiomes) {
            for (ClimateBand band : ClimateBand.values()) {
                landByBand.put(band, new ArrayList<>());
            }

            List<Holder<Biome>> rawShallowOceans = new ArrayList<>();
            List<Holder<Biome>> rawDeepOceans = new ArrayList<>();
            Holder<Biome> river = null;
            Holder<Biome> fRiver = null;
            Holder<Biome> beach = null;
            Holder<Biome> sBeach = null;

            List<Holder<Biome>> sortedBiomes = allBiomes.stream()
                    .sorted(Comparator.comparing(FractalPalette::idString))
                    .toList();

            for (Holder<Biome> holder : sortedBiomes) {
                String path = idPath(holder);
                if (path.contains("void") || path.contains("mushroom")) {
                    continue;
                }

                if (holder.is(BiomeTags.IS_OCEAN) || path.contains("ocean")) {
                    if (holder.is(BiomeTags.IS_DEEP_OCEAN) || path.contains("deep")) {
                        rawDeepOceans.add(holder);
                    } else {
                        rawShallowOceans.add(holder);
                    }
                    continue;
                }

                if (holder.is(BiomeTags.IS_RIVER) || path.contains("river")) {
                    if (path.contains("frozen") || holder.value().getBaseTemperature() <= 0.15F) {
                        if (fRiver == null) fRiver = holder;
                    } else if (river == null) {
                        river = holder;
                    }
                    continue;
                }

                if (holder.is(BiomeTags.IS_BEACH) || path.contains("beach") || path.contains("shore")) {
                    if (path.contains("stony")) {
                        continue;
                    }
                    if (path.contains("snowy") || holder.value().getBaseTemperature() <= 0.15F) {
                        if (sBeach == null) sBeach = holder;
                    } else if (beach == null) {
                        beach = holder;
                    }
                    continue;
                }

                ClimateBand band = classifyBiome(holder);
                landByBand.get(band).add(holder);
            }

            this.normalRiver = river;
            this.frozenRiver = fRiver;
            this.normalBeach = beach;
            this.snowyBeach = sBeach;

            fillOceanMap(rawShallowOceans, shallowOceans);
            fillOceanMap(rawDeepOceans, deepOceans);

            // Ensure every band has a fallback list from the nearest populated band.
            for (ClimateBand band : ClimateBand.values()) {
                if (landByBand.get(band).isEmpty()) {
                    landByBand.get(band).addAll(findNearestBandBiomes(band));
                }
            }
        }

        public Holder<Biome> remap(Holder<Biome> original, ClimateBand targetBand) {
            String path = idPath(original);
            if (path.contains("void") || path.contains("mushroom")) {
                return original;
            }

            if (original.is(BiomeTags.IS_OCEAN) || path.contains("ocean")) {
                boolean deep = original.is(BiomeTags.IS_DEEP_OCEAN) || path.contains("deep");
                Map<ClimateBand, Holder<Biome>> map = deep && !deepOceans.isEmpty() ? deepOceans : shallowOceans;
                Holder<Biome> mapped = map.get(targetBand);
                return mapped != null ? mapped : original;
            }

            if (original.is(BiomeTags.IS_RIVER) || path.contains("river")) {
                if (targetBand == ClimateBand.COLD && frozenRiver != null) {
                    return frozenRiver;
                }
                if (targetBand != ClimateBand.COLD && normalRiver != null) {
                    return normalRiver;
                }
                return original;
            }

            if (original.is(BiomeTags.IS_BEACH) || path.contains("beach") || path.contains("shore")) {
                if (path.contains("stony")) {
                    return original;
                }
                if (targetBand == ClimateBand.COLD && snowyBeach != null) {
                    return snowyBeach;
                }
                if (targetBand != ClimateBand.COLD && normalBeach != null) {
                    return normalBeach;
                }
                return original;
            }

            ClimateBand currentBand = classifyBiome(original);
            if (currentBand == targetBand) {
                return original;
            }

            List<Holder<Biome>> targetList = landByBand.get(targetBand);
            if (targetList == null || targetList.isEmpty()) {
                return original;
            }

            int idx = Math.floorMod(path.hashCode(), targetList.size());
            return targetList.get(idx);
        }

        private List<Holder<Biome>> findNearestBandBiomes(ClimateBand target) {
            ClimateBand[] order = ClimateBand.values();
            int targetIdx = target.ordinal();
            for (int dist = 1; dist < order.length; dist++) {
                if (targetIdx - dist >= 0) {
                    List<Holder<Biome>> candidate = landByBand.get(order[targetIdx - dist]);
                    if (!candidate.isEmpty()) {
                        return candidate;
                    }
                }
                if (targetIdx + dist < order.length) {
                    List<Holder<Biome>> candidate = landByBand.get(order[targetIdx + dist]);
                    if (!candidate.isEmpty()) {
                        return candidate;
                    }
                }
            }
            return List.of();
        }

        private static void fillOceanMap(List<Holder<Biome>> oceans, Map<ClimateBand, Holder<Biome>> dest) {
            if (oceans.isEmpty()) {
                return;
            }
            Holder<Biome> frozen = findOcean(oceans, "frozen");
            Holder<Biome> cold = findOcean(oceans, "cold");
            Holder<Biome> lukewarm = findOcean(oceans, "lukewarm");
            Holder<Biome> warm = findOcean(oceans, "warm");
            Holder<Biome> normal = oceans.stream()
                    .filter(h -> {
                        String p = idPath(h);
                        return !p.contains("frozen") && !p.contains("cold") && !p.contains("lukewarm") && !p.contains("warm");
                    })
                    .findFirst()
                    .orElse(oceans.getFirst());

            dest.put(ClimateBand.COLD, frozen != null ? frozen : (cold != null ? cold : normal));
            dest.put(ClimateBand.COOL, cold != null ? cold : normal);
            dest.put(ClimateBand.NORMAL, normal);
            dest.put(ClimateBand.WARM, lukewarm != null ? lukewarm : (warm != null ? warm : normal));
            dest.put(ClimateBand.HOT, warm != null ? warm : (lukewarm != null ? lukewarm : normal));
        }

        private static Holder<Biome> findOcean(List<Holder<Biome>> oceans, String keyword) {
            return oceans.stream()
                    .filter(h -> idPath(h).contains(keyword))
                    .findFirst()
                    .orElse(null);
        }

        private static ClimateBand classifyBiome(Holder<Biome> holder) {
            String path = idPath(holder);
            if (holder.is(BiomeTags.IS_JUNGLE) || holder.is(BiomeTags.IS_SAVANNA)
                    || path.contains("jungle") || path.contains("savanna") || path.contains("mangrove")) {
                return ClimateBand.WARM;
            }
            if (holder.is(BiomeTags.IS_BADLANDS) || path.contains("desert") || path.contains("badlands")) {
                return ClimateBand.HOT;
            }
            float temp = holder.value().getBaseTemperature();
            if (temp <= 0.15F || path.contains("snowy") || path.contains("frozen") || path.contains("ice")) {
                return ClimateBand.COLD;
            }
            if (temp <= 0.45F || holder.is(BiomeTags.IS_TAIGA) || path.contains("taiga") || path.contains("extreme_hills") || path.contains("windswept")) {
                return ClimateBand.COOL;
            }
            if (temp <= 0.85F) {
                return ClimateBand.NORMAL;
            }
            if (temp <= 1.25F) {
                return ClimateBand.WARM;
            }
            return ClimateBand.HOT;
        }

        private static String idPath(Holder<Biome> holder) {
            return holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        }

        private static String idString(Holder<Biome> holder) {
            return holder.unwrapKey().map(k -> k.identifier().toString()).orElse("");
        }
    }
}
