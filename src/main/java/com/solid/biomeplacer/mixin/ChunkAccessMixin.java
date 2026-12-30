package com.solid.biomeplacer.mixin;

import com.solid.biomeplacer.engine.BiomeReplacerEngine;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Wraps the {@link BiomeResolver} used to fill the 4x4x4 quart biome grid of every chunk.
 * This is the primary hot path for 3D biome sampling during world generation and applies to
 * vanilla as well as modded {@code BiomeSource} implementations.
 */
@Mixin(ChunkAccess.class)
public abstract class ChunkAccessMixin {
    @ModifyVariable(
            method = "fillBiomesFromNoise(Lnet/minecraft/world/level/biome/BiomeResolver;Lnet/minecraft/world/level/biome/Climate$Sampler;)V",
            at = @At("HEAD"),
            argsOnly = true,
            index = 1
    )
    private BiomeResolver solidbiome$wrapBiomeResolver(BiomeResolver resolver) {
        return BiomeReplacerEngine.wrapResolver(resolver);
    }
}
