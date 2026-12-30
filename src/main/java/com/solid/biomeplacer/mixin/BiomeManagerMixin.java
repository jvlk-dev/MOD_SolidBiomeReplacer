package com.solid.biomeplacer.mixin;

import com.solid.biomeplacer.engine.BiomeReplacerEngine;
import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Wraps generator-backed biome sources when a dedicated {@link BiomeManager} is derived from
 * them (for example during carving). Biome managers that read already-filled chunk data do not
 * pass through this method and therefore never apply the replacement twice.
 */
@Mixin(BiomeManager.class)
public abstract class BiomeManagerMixin {
    @ModifyVariable(
            method = "withDifferentSource(Lnet/minecraft/world/level/biome/BiomeManager$NoiseBiomeSource;)Lnet/minecraft/world/level/biome/BiomeManager;",
            at = @At("HEAD"),
            argsOnly = true,
            ordinal = 0
    )
    private BiomeManager.NoiseBiomeSource solidbiome$wrapNoiseSource(BiomeManager.NoiseBiomeSource source) {
        return BiomeReplacerEngine.wrapNoiseSource(source);
    }
}
