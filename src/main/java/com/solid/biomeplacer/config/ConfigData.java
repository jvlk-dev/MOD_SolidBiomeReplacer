package com.solid.biomeplacer.config;

import java.util.List;

/**
 * Immutable representation of {@code config/solid_biome_replacer.json}.
 */
public final class ConfigData {
    public static final double DEFAULT_SCALE = 0.005D;
    public static final double DEFAULT_AMPLITUDE = 32.0D;
    public static final boolean DEFAULT_CLAMP_SKY_TO_SURFACE = true;

    public static final ConfigData EMPTY = new ConfigData(
            TemperatureSettings.defaults(),
            new NoiseSettings(true, DEFAULT_SCALE, DEFAULT_AMPLITUDE),
            DEFAULT_CLAMP_SKY_TO_SURFACE,
            List.of()
    );

    private final TemperatureSettings temperature;
    private final NoiseSettings noise;
    private final boolean clampSkyToSurface;
    private final List<BiomeRule> rules;

    public ConfigData(TemperatureSettings temperature, NoiseSettings noise, boolean clampSkyToSurface,
                      List<BiomeRule> rules) {
        this.temperature = temperature == null ? TemperatureSettings.defaults() : temperature;
        this.noise = noise == null ? new NoiseSettings(true, DEFAULT_SCALE, DEFAULT_AMPLITUDE) : noise;
        this.clampSkyToSurface = clampSkyToSurface;
        this.rules = rules == null ? List.of() : List.copyOf(rules);
    }

    public ConfigData(TemperatureSettings temperature, NoiseSettings noise, List<BiomeRule> rules) {
        this(temperature, noise, DEFAULT_CLAMP_SKY_TO_SURFACE, rules);
    }

    public ConfigData(NoiseSettings noise, List<BiomeRule> rules) {
        this(TemperatureSettings.defaults(), noise, DEFAULT_CLAMP_SKY_TO_SURFACE, rules);
    }

    public TemperatureSettings temperature() {
        return this.temperature;
    }

    public NoiseSettings noise() {
        return this.noise;
    }

    public boolean clampSkyToSurface() {
        return this.clampSkyToSurface;
    }

    public List<BiomeRule> rules() {
        return this.rules;
    }

    public static final class TemperatureSettings {
        public static final int DEFAULT_BASE_Y = 80;
        public static final int DEFAULT_TARGET_SNOW_LINE_Y = 400;
        public static final float DEFAULT_LAPSE_DIVISOR = 3200.0F;
        public static final float FREEZING_TEMPERATURE = 0.15F;

        private final boolean enabled;
        private final int baseY;
        private final int targetSnowLineY;
        private final float lapseDivisor;
        private final boolean useTargetSnowLine;

        public TemperatureSettings(boolean enabled, int baseY, int targetSnowLineY,
                                   float lapseDivisor, boolean useTargetSnowLine) {
            this.enabled = enabled;
            this.baseY = baseY;
            this.targetSnowLineY = targetSnowLineY;
            this.useTargetSnowLine = useTargetSnowLine;
            this.lapseDivisor = Float.isFinite(lapseDivisor) && lapseDivisor > 0.0F
                    ? lapseDivisor
                    : DEFAULT_LAPSE_DIVISOR;
        }

        public static TemperatureSettings defaults() {
            return new TemperatureSettings(true, DEFAULT_BASE_Y, DEFAULT_TARGET_SNOW_LINE_Y,
                    DEFAULT_LAPSE_DIVISOR, false);
        }

        public boolean enabled() {
            return this.enabled;
        }

        public int baseY() {
            return this.baseY;
        }

        public int targetSnowLineY() {
            return this.targetSnowLineY;
        }

        public float lapseDivisor() {
            return this.lapseDivisor;
        }

        public boolean useTargetSnowLine() {
            return this.useTargetSnowLine;
        }

        /**
         * Returns the vertical lapse divisor to use for a biome with the given base temperature.
         * When the target snow line helper is active, the divisor is derived per biome so that
         * {@code targetSnowLineY} lands on the freezing threshold.
         */
        public float lapseDivisorFor(float baseTemp) {
            if (!this.useTargetSnowLine) {
                return this.lapseDivisor;
            }
            int span = this.targetSnowLineY - this.baseY;
            float delta = baseTemp - FREEZING_TEMPERATURE;
            if (span <= 0 || delta <= 0.0F) {
                return DEFAULT_LAPSE_DIVISOR;
            }
            float derived = span / delta;
            return Float.isFinite(derived) && derived > 0.0F ? derived : DEFAULT_LAPSE_DIVISOR;
        }
    }

    public static final class NoiseSettings {
        private final boolean enabled;
        private final double scale;
        private final double amplitude;

        public NoiseSettings(boolean enabled, double scale, double amplitude) {
            this.enabled = enabled;
            this.scale = Double.isFinite(scale) ? scale : DEFAULT_SCALE;
            this.amplitude = Double.isFinite(amplitude) ? amplitude : DEFAULT_AMPLITUDE;
        }

        public boolean enabled() {
            return this.enabled;
        }

        public double scale() {
            return this.scale;
        }

        public double amplitude() {
            return this.amplitude;
        }
    }

    public static final class BiomeRule {
        private final List<String> from;
        private final List<Zone> zones;

        public BiomeRule(List<String> from, List<Zone> zones) {
            this.from = from == null ? List.of() : List.copyOf(from);
            this.zones = zones == null ? List.of() : List.copyOf(zones);
        }

        public List<String> from() {
            return this.from;
        }

        public List<Zone> zones() {
            return this.zones;
        }
    }

    /**
     * Vertical replacement band. {@code minY} is inclusive and {@code maxY} is exclusive.
     */
    public static final class Zone {
        private final int minY;
        private final int maxY;
        private final String to;

        public Zone(int minY, int maxY, String to) {
            this.minY = minY;
            this.maxY = maxY;
            this.to = to == null ? "" : to.trim();
        }

        public int minY() {
            return this.minY;
        }

        public int maxY() {
            return this.maxY;
        }

        public String to() {
            return this.to;
        }
    }
}
