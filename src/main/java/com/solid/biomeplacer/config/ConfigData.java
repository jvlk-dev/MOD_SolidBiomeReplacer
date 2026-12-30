package com.solid.biomeplacer.config;

import java.util.List;

/**
 * Immutable representation of {@code config/solid_biome_replacer.json}.
 */
public final class ConfigData {
    public static final double DEFAULT_SCALE = 0.005D;
    public static final double DEFAULT_AMPLITUDE = 32.0D;

    public static final ConfigData EMPTY = new ConfigData(
            new NoiseSettings(true, DEFAULT_SCALE, DEFAULT_AMPLITUDE),
            List.of()
    );

    private final NoiseSettings noise;
    private final List<BiomeRule> rules;

    public ConfigData(NoiseSettings noise, List<BiomeRule> rules) {
        this.noise = noise == null ? new NoiseSettings(true, DEFAULT_SCALE, DEFAULT_AMPLITUDE) : noise;
        this.rules = rules == null ? List.of() : List.copyOf(rules);
    }

    public NoiseSettings noise() {
        return this.noise;
    }

    public List<BiomeRule> rules() {
        return this.rules;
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
