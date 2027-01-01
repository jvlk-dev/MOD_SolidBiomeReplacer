package com.solid.biomeplacer.engine;

import com.mojang.logging.LogUtils;
import com.solid.biomeplacer.config.ConfigData;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Climate;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Bakes configuration strings into registry holders once, then evaluates biome replacements
 * in constant time on the world-generation hot path.
 */
public final class BiomeReplacerEngine {
    private static final Logger LOGGER = LogUtils.getLogger();

    private static volatile BakedState STATE = BakedState.EMPTY;

    private BiomeReplacerEngine() {
    }

    /**
     * Resolves every biome id and biome tag against the live registry. Must be called when tags
     * are bound (server about to start or level load), never during chunk generation.
     */
    public static synchronized void bake(ConfigData config, RegistryAccess registryAccess, long seed) {
        if (config == null || registryAccess == null) {
            STATE = BakedState.EMPTY;
            return;
        }

        Registry<Biome> registry;
        try {
            registry = registryAccess.registryOrThrow(Registries.BIOME);
        } catch (RuntimeException e) {
            LOGGER.error("Biome registry is unavailable; biome replacement disabled", e);
            STATE = BakedState.EMPTY;
            return;
        }

        IdentityHashMap<Holder<Biome>, List<BakedZone>> perSource = new IdentityHashMap<>();
        int resolvedRules = 0;
        int skippedZones = 0;

        for (int ruleIndex = 0; ruleIndex < config.rules().size(); ruleIndex++) {
            ConfigData.BiomeRule rule = config.rules().get(ruleIndex);
            Set<Holder<Biome>> sources = Collections.newSetFromMap(new IdentityHashMap<>());

            for (String token : rule.from()) {
                collectSources(registry, token, sources, ruleIndex);
            }
            if (sources.isEmpty()) {
                continue;
            }

            List<BakedZone> zones = new ArrayList<>(rule.zones().size());
            for (ConfigData.Zone zone : rule.zones()) {
                Holder<Biome> target = resolveBiome(registry, zone.to());
                if (target == null) {
                    skippedZones++;
                    continue;
                }
                zones.add(new BakedZone(zone.minY(), zone.maxY(), target));
            }
            if (zones.isEmpty()) {
                continue;
            }

            resolvedRules++;
            for (Holder<Biome> source : sources) {
                perSource.computeIfAbsent(source, key -> new ArrayList<>()).addAll(zones);
            }
        }

        if (perSource.isEmpty()) {
            STATE = BakedState.EMPTY;
            LOGGER.info("Biome replacement inactive (no usable rules; skipped {} zone(s))", skippedZones);
            return;
        }

        IdentityHashMap<Holder<Biome>, ZoneSet> bakedRules = new IdentityHashMap<>(perSource.size());
        int bakedZoneCount = 0;
        for (Map.Entry<Holder<Biome>, List<BakedZone>> entry : perSource.entrySet()) {
            List<BakedZone> list = entry.getValue();
            ZoneSet set = ZoneSet.of(list);
            bakedRules.put(entry.getKey(), set);
            bakedZoneCount += set.size();
        }

        ConfigData.NoiseSettings noiseSettings = config.noise();
        float scale = (float) noiseSettings.scale();
        float amplitude = (float) noiseSettings.amplitude();
        boolean noiseEnabled = noiseSettings.enabled() && amplitude != 0.0F;
        FastNoiseLite noise = noiseEnabled ? new FastNoiseLite(seed) : null;

        STATE = new BakedState(noiseEnabled, scale, amplitude, noise, config.clampSkyToSurface(), bakedRules);
        LOGGER.info("Baked {} biome source(s), {} rule(s), {} zone(s) (noise {}, clamp_sky_to_surface {}, seed {})",
                bakedRules.size(), resolvedRules, bakedZoneCount, noiseEnabled, config.clampSkyToSurface(), seed);
    }

    public static void clear() {
        STATE = BakedState.EMPTY;
    }

    public static boolean isActive() {
        return STATE != BakedState.EMPTY;
    }

    public static boolean needsSurfaceContext() {
        BakedState state = STATE;
        return state != BakedState.EMPTY && state.clampSkyToSurface;
    }

    /**
     * Replaces {@code original} according to the baked elevation rules. Allocation-free and O(1):
     * one identity map lookup followed by integer range comparisons.
     */
    public static Holder<Biome> evaluate(Holder<Biome> original, int quartX, int quartY, int quartZ) {
        if (original == null) {
            return null;
        }
        BakedState state = STATE;
        if (state == BakedState.EMPTY) {
            return original;
        }

        ZoneSet zones = state.rules.get(original);
        if (zones == null) {
            return original;
        }

        int blockY = quartY << 2;
        if (state.clampSkyToSurface) {
            SurfaceContext context = SurfaceContext.current();
            if (context != null) {
                int surfaceY = context.surfaceY(quartX, quartZ);
                if (surfaceY > context.minBuildHeight() && blockY > surfaceY) {
                    blockY = surfaceY;
                }
            }
        }

        int effectiveY = blockY;
        if (state.noiseEnabled) {
            int blockX = quartX << 2;
            int blockZ = quartZ << 2;
            float noiseValue = state.noise.getNoise(blockX * state.scale, blockZ * state.scale);
            effectiveY += (int) (noiseValue * state.amplitude);
        }

        int[] minY = zones.minY;
        int[] maxY = zones.maxY;
        for (int i = 0; i < minY.length; i++) {
            if (effectiveY >= minY[i] && effectiveY < maxY[i]) {
                return zones.targets[i];
            }
        }
        return original;
    }

    public static BiomeResolver wrapResolver(BiomeResolver resolver) {
        if (resolver == null || resolver instanceof ReplacingBiomeResolver) {
            return resolver;
        }
        return new ReplacingBiomeResolver(resolver);
    }

    public static BiomeManager.NoiseBiomeSource wrapNoiseSource(BiomeManager.NoiseBiomeSource source) {
        if (source == null || source instanceof ReplacingNoiseSource) {
            return source;
        }
        return new ReplacingNoiseSource(source);
    }

    private static void collectSources(Registry<Biome> registry, String token, Set<Holder<Biome>> out, int ruleIndex) {
        String value = token.trim();
        if (value.isEmpty()) {
            return;
        }

        if (value.charAt(0) == '#') {
            ResourceLocation tagId = ResourceLocation.tryParse(value.substring(1));
            if (tagId == null) {
                LOGGER.warn("Rule #{}: invalid biome tag '{}'", ruleIndex, value);
                return;
            }
            TagKey<Biome> tagKey = TagKey.create(Registries.BIOME, tagId);
            Optional<HolderSet.Named<Biome>> tag = registry.getTag(tagKey);
            if (tag.isEmpty()) {
                LOGGER.warn("Rule #{}: unknown biome tag '{}'", ruleIndex, value);
                return;
            }
            boolean foundAny = false;
            for (Holder<Biome> holder : tag.get()) {
                out.add(holder);
                foundAny = true;
            }
            if (!foundAny) {
                LOGGER.warn("Rule #{}: biome tag '{}' is empty", ruleIndex, value);
            }
            return;
        }

        Holder<Biome> holder = resolveBiome(registry, value);
        if (holder != null) {
            out.add(holder);
        } else {
            LOGGER.warn("Rule #{}: skipping unknown biome '{}'", ruleIndex, value);
        }
    }

    private static Holder<Biome> resolveBiome(Registry<Biome> registry, String rawId) {
        if (rawId == null) {
            return null;
        }
        String value = rawId.trim();
        if (value.isEmpty() || value.charAt(0) == '#') {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null) {
            return null;
        }
        ResourceKey<Biome> key = ResourceKey.create(Registries.BIOME, id);
        Optional<Holder.Reference<Biome>> holder = registry.getHolder(key);
        return holder.map(h -> (Holder<Biome>) h).orElse(null);
    }

    private static final class BakedState {
        private static final BakedState EMPTY = new BakedState(false, 0.0F, 0.0F, null, true, new IdentityHashMap<>());

        private final boolean noiseEnabled;
        private final float scale;
        private final float amplitude;
        private final FastNoiseLite noise;
        private final boolean clampSkyToSurface;
        private final IdentityHashMap<Holder<Biome>, ZoneSet> rules;

        private BakedState(boolean noiseEnabled, float scale, float amplitude, FastNoiseLite noise,
                           boolean clampSkyToSurface, IdentityHashMap<Holder<Biome>, ZoneSet> rules) {
            this.noiseEnabled = noiseEnabled;
            this.scale = scale;
            this.amplitude = amplitude;
            this.noise = noise;
            this.clampSkyToSurface = clampSkyToSurface;
            this.rules = rules;
        }
    }

    private static final class BakedZone {
        private final int minY;
        private final int maxY;
        private final Holder<Biome> target;

        private BakedZone(int minY, int maxY, Holder<Biome> target) {
            this.minY = minY;
            this.maxY = maxY;
            this.target = target;
        }
    }

    private static final class ZoneSet {
        private final int[] minY;
        private final int[] maxY;
        private final Holder<Biome>[] targets;

        private ZoneSet(int[] minY, int[] maxY, Holder<Biome>[] targets) {
            this.minY = minY;
            this.maxY = maxY;
            this.targets = targets;
        }

        @SuppressWarnings("unchecked")
        private static ZoneSet of(List<BakedZone> zones) {
            int size = zones.size();
            int[] minY = new int[size];
            int[] maxY = new int[size];
            Holder<Biome>[] targets = (Holder<Biome>[]) new Holder<?>[size];
            for (int i = 0; i < size; i++) {
                BakedZone zone = zones.get(i);
                minY[i] = zone.minY;
                maxY[i] = zone.maxY;
                targets[i] = zone.target;
            }
            return new ZoneSet(minY, maxY, targets);
        }

        private int size() {
            return this.minY.length;
        }
    }

    private static final class ReplacingBiomeResolver implements BiomeResolver {
        private final BiomeResolver delegate;

        private ReplacingBiomeResolver(BiomeResolver delegate) {
            this.delegate = delegate;
        }

        @Override
        public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ, Climate.Sampler sampler) {
            Holder<Biome> original = this.delegate.getNoiseBiome(quartX, quartY, quartZ, sampler);
            return BiomeReplacerEngine.evaluate(original, quartX, quartY, quartZ);
        }
    }

    private static final class ReplacingNoiseSource implements BiomeManager.NoiseBiomeSource {
        private final BiomeManager.NoiseBiomeSource delegate;

        private ReplacingNoiseSource(BiomeManager.NoiseBiomeSource delegate) {
            this.delegate = delegate;
        }

        @Override
        public Holder<Biome> getNoiseBiome(int quartX, int quartY, int quartZ) {
            Holder<Biome> original = this.delegate.getNoiseBiome(quartX, quartY, quartZ);
            return BiomeReplacerEngine.evaluate(original, quartX, quartY, quartZ);
        }
    }
}
