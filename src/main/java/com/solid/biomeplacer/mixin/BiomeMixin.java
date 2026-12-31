package com.solid.biomeplacer.mixin;

import com.solid.biomeplacer.config.ConfigData;
import com.solid.biomeplacer.config.ConfigManager;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.synth.PerlinSimplexNoise;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces vanilla's 800-block vertical temperature lapse rate with a configurable divisor so
 * tall worlds (1000m+) do not freeze at low elevations.
 */
@Mixin(Biome.class)
public abstract class BiomeMixin {
    @Shadow
    @Final
    private static PerlinSimplexNoise TEMPERATURE_NOISE;

    @Shadow
    @Final
    private Biome.ClimateSettings climateSettings;

    @Shadow
    public abstract float getBaseTemperature();

    @Inject(method = "getHeightAdjustedTemperature", at = @At("HEAD"), cancellable = true)
    private void solidbiome$scaleVerticalTemperature(BlockPos pos, CallbackInfoReturnable<Float> cir) {
        ConfigData.TemperatureSettings settings = ConfigManager.get().temperature();
        if (!settings.enabled()) {
            return;
        }

        float baseTemp = this.climateSettings.temperatureModifier().modifyTemperature(pos, this.getBaseTemperature());
        int baseY = settings.baseY();
        if (pos.getY() > baseY) {
            float noise = (float)(TEMPERATURE_NOISE.getValue((double)((float)pos.getX() / 8.0F), (double)((float)pos.getZ() / 8.0F), false) * 8.0D);
            float lapseDivisor = settings.lapseDivisorFor(baseTemp);
            cir.setReturnValue(baseTemp - (noise + (float)pos.getY() - (float)baseY) / lapseDivisor);
        } else {
            cir.setReturnValue(baseTemp);
        }
    }
}
