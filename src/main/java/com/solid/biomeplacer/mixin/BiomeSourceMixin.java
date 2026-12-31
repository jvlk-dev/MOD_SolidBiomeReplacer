package com.solid.biomeplacer.mixin;

import com.solid.biomeplacer.engine.BiomeReplacerEngine;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Intercepts the 3D biome queries performed by the concrete search methods defined on
 * {@link BiomeSource} itself (used by {@code /locate biome}, structure placement and mods).
 *
 * <p>{@code BiomeSource#getNoiseBiome(int, int, int, Climate.Sampler)} is abstract in 1.20.1 and
 * therefore cannot carry a Mixin injection; the actual chunk-generation hot path is intercepted
 * on the {@code BiomeResolver} passed into chunk biome fill (see {@code ChunkAccessMixin}) and on
 * generator biome sources (see {@code BiomeManagerMixin}). The redirects below cover direct
 * sampling performed inside {@code BiomeSource}.</p>
 */
@Mixin(BiomeSource.class)
public abstract class BiomeSourceMixin {
    private static final String GET_NOISE_BIOME =
            "Lnet/minecraft/world/level/biome/BiomeSource;getNoiseBiome(IIILnet/minecraft/world/level/biome/Climate$Sampler;)Lnet/minecraft/core/Holder;";
    private static final int SEA_LEVEL_QUART_Y = 64 >> 2;

    @Redirect(
            method = {
                    "getBiomesWithin(IIIILnet/minecraft/world/level/biome/Climate$Sampler;)Ljava/util/Set;",
                    "findClosestBiome3d(Lnet/minecraft/core/BlockPos;IIILjava/util/function/Predicate;Lnet/minecraft/world/level/biome/Climate$Sampler;Lnet/minecraft/world/level/LevelReader;)Lcom/mojang/datafixers/util/Pair;"
            },
            at = @At(value = "INVOKE", target = GET_NOISE_BIOME)
    )
    private Holder<Biome> solidbiome$replaceSampledBiome(BiomeSource source, int quartX, int quartY, int quartZ,
                                                         Climate.Sampler sampler) {
        Holder<Biome> original = source.getNoiseBiome(quartX, quartY, quartZ, sampler);
        return BiomeReplacerEngine.evaluate(original, quartX, quartY, quartZ);
    }

    @Redirect(
            method = "findBiomeHorizontal(IIIIILjava/util/function/Predicate;Lnet/minecraft/util/RandomSource;ZLnet/minecraft/world/level/biome/Climate$Sampler;)Lcom/mojang/datafixers/util/Pair;",
            at = @At(value = "INVOKE", target = GET_NOISE_BIOME)
    )
    private Holder<Biome> solidbiome$replaceSampledBiomeHorizontal(BiomeSource source, int quartX, int quartY,
                                                                   int quartZ, Climate.Sampler sampler) {
        Holder<Biome> original = source.getNoiseBiome(quartX, quartY, quartZ, sampler);
        // Horizontal searches pass the caller's Y (usually sea level) as a placeholder. If it
        // collapsed to 0, sample at sea level (Y=64) so high-altitude alpine biomes cannot leak
        // into 2D surface checks. QuartPos.fromBlock(64) == 16, so blockY = quartY << 2 == 64.
        int surfaceQuartY = quartY == 0 ? SEA_LEVEL_QUART_Y : quartY;
        return BiomeReplacerEngine.evaluate(original, quartX, surfaceQuartY, quartZ);
    }
}
