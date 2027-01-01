package com.solid.biomeplacer.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads, validates and caches {@code config/solid_biome_replacer.json}.
 *
 * <p>Parsing happens once on startup. The game hot path never touches JSON or strings.</p>
 */
public final class ConfigManager {
    public static final String FILE_NAME = "solid_biome_replacer.json";
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final String DEFAULT_CONFIG_JSON = """
            {
              "clamp_sky_to_surface": true,
              "temperature": {
                "enabled": true,
                "base_y": 80,
                "target_snow_line_y": 400,
                "lapse_divisor": 3200.0
              },
              "noise": {
                "enabled": true,
                "scale": 0.005,
                "amplitude": 32.0
              },
              "rules": [
                {
                  "comment": "Temperate elevations: Forest/Plains -> Meadow -> Snowy Slopes -> Glacial Summits",
                  "from": ["minecraft:forest", "minecraft:birch_forest", "minecraft:plains"],
                  "zones": [
                    { "min_y": 160, "max_y": 280, "to": "minecraft:meadow" },
                    { "min_y": 280, "max_y": 480, "to": "minecraft:snowy_slopes" },
                    { "min_y": 480, "max_y": 2048, "to": "minecraft:jagged_peaks" }
                  ]
                },
                {
                  "comment": "Arid elevations: Savanna/Desert -> Stony Peaks -> Glacial Summits",
                  "from": ["minecraft:desert", "minecraft:savanna", "minecraft:badlands"],
                  "zones": [
                    { "min_y": 180, "max_y": 480, "to": "minecraft:stony_peaks" },
                    { "min_y": 480, "max_y": 2048, "to": "minecraft:jagged_peaks" }
                  ]
                }
              ]
            }
            """;

    private static volatile ConfigData cached = ConfigData.EMPTY;

    private ConfigManager() {
    }

    public static Path getConfigPath() {
        return FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
    }

    /**
     * Creates the default configuration file when none exists. Safe to call on the main thread.
     */
    public static void ensureDefaultConfig() {
        try {
            Path path = getConfigPath();
            if (!Files.exists(path)) {
                writeDefaultConfig(path);
                LOGGER.info("Created default configuration at {}", path);
            }
        } catch (Exception e) {
            LOGGER.error("Failed to create default configuration file", e);
        }
    }

    /**
     * Re-reads the configuration from disk and updates the cache.
     */
    public static synchronized ConfigData reload() {
        Path path = getConfigPath();
        try {
            if (!Files.exists(path)) {
                writeDefaultConfig(path);
            }
            String json = Files.readString(path, StandardCharsets.UTF_8);
            ConfigData parsed = parse(json);
            cached = parsed;
            LOGGER.info("Loaded {} biome replacement rule(s) from {} (clamp_sky_to_surface={})",
                    parsed.rules().size(), path, parsed.clampSkyToSurface());
            return parsed;
        } catch (Exception e) {
            LOGGER.error("Failed to load configuration from {}; biome replacement disabled", path, e);
            cached = ConfigData.EMPTY;
            return cached;
        }
    }

    public static ConfigData get() {
        return cached;
    }

    private static void writeDefaultConfig(Path path) throws IOException {
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(path, DEFAULT_CONFIG_JSON, StandardCharsets.UTF_8);
    }

    public static ConfigData parse(String json) {
        JsonObject root;
        try {
            JsonElement element = JsonParser.parseString(json);
            if (element == null || !element.isJsonObject()) {
                LOGGER.error("Biome replacer config root must be a JSON object; using empty configuration");
                return ConfigData.EMPTY;
            }
            root = element.getAsJsonObject();
        } catch (RuntimeException e) {
            LOGGER.error("Biome replacer config contains invalid JSON; using empty configuration", e);
            return ConfigData.EMPTY;
        }

        ConfigData.TemperatureSettings temperature = parseTemperature(root.get("temperature"));
        ConfigData.NoiseSettings noise = parseNoise(root.get("noise"));
        boolean clampSkyToSurface = readBooleanOr(root.get("clamp_sky_to_surface"),
                ConfigData.DEFAULT_CLAMP_SKY_TO_SURFACE, "clamp_sky_to_surface");
        List<ConfigData.BiomeRule> rules = new ArrayList<>();

        JsonElement rulesElement = root.get("rules");
        if (rulesElement != null && rulesElement.isJsonArray()) {
            int index = 0;
            for (JsonElement ruleElement : rulesElement.getAsJsonArray()) {
                ConfigData.BiomeRule rule = parseRule(ruleElement, index++);
                if (rule != null) {
                    rules.add(rule);
                }
            }
        }

        return new ConfigData(temperature, noise, clampSkyToSurface, rules);
    }

    private static ConfigData.TemperatureSettings parseTemperature(JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return ConfigData.TemperatureSettings.defaults();
        }

        JsonObject temperature = element.getAsJsonObject();
        boolean enabled = readBoolean(temperature.get("enabled"), true);
        int baseY = readIntOr(temperature.get("base_y"), ConfigData.TemperatureSettings.DEFAULT_BASE_Y, "temperature.base_y");
        int targetSnowLineY = readIntOr(temperature.get("target_snow_line_y"),
                ConfigData.TemperatureSettings.DEFAULT_TARGET_SNOW_LINE_Y, "temperature.target_snow_line_y");

        float lapseDivisor = ConfigData.TemperatureSettings.DEFAULT_LAPSE_DIVISOR;
        boolean useTargetSnowLine = false;
        JsonElement divisorElement = temperature.get("lapse_divisor");
        if (divisorElement != null && !divisorElement.isJsonNull()) {
            double value = readDouble(divisorElement, Double.NaN);
            if (Double.isFinite(value) && value > 0.0D) {
                lapseDivisor = (float) value;
            } else {
                LOGGER.warn("Invalid temperature.lapse_divisor; deriving divisor from target_snow_line_y");
                useTargetSnowLine = true;
            }
        } else if (temperature.has("target_snow_line_y")) {
            useTargetSnowLine = true;
        }

        if (useTargetSnowLine && targetSnowLineY <= baseY) {
            LOGGER.warn("temperature.target_snow_line_y ({}) must be greater than base_y ({}); using lapse_divisor {}",
                    targetSnowLineY, baseY, ConfigData.TemperatureSettings.DEFAULT_LAPSE_DIVISOR);
            useTargetSnowLine = false;
            lapseDivisor = ConfigData.TemperatureSettings.DEFAULT_LAPSE_DIVISOR;
        }

        return new ConfigData.TemperatureSettings(enabled, baseY, targetSnowLineY, lapseDivisor, useTargetSnowLine);
    }

    private static int readIntOr(JsonElement element, int fallback, String fieldName) {
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        Integer value = readInt(element);
        if (value == null) {
            LOGGER.warn("Invalid {}; falling back to {}", fieldName, fallback);
            return fallback;
        }
        return value;
    }

    private static ConfigData.NoiseSettings parseNoise(JsonElement element) {
        boolean enabled = true;
        double scale = ConfigData.DEFAULT_SCALE;
        double amplitude = ConfigData.DEFAULT_AMPLITUDE;

        if (element != null && element.isJsonObject()) {
            JsonObject noise = element.getAsJsonObject();
            enabled = readBoolean(noise.get("enabled"), enabled);
            scale = readDouble(noise.get("scale"), scale);
            amplitude = readDouble(noise.get("amplitude"), amplitude);
        }

        if (!Double.isFinite(scale)) {
            LOGGER.warn("Invalid noise scale; falling back to {}", ConfigData.DEFAULT_SCALE);
            scale = ConfigData.DEFAULT_SCALE;
        }
        if (!Double.isFinite(amplitude)) {
            LOGGER.warn("Invalid noise amplitude; falling back to {}", ConfigData.DEFAULT_AMPLITUDE);
            amplitude = ConfigData.DEFAULT_AMPLITUDE;
        }
        return new ConfigData.NoiseSettings(enabled, scale, amplitude);
    }

    private static ConfigData.BiomeRule parseRule(JsonElement element, int ruleIndex) {
        if (element == null || !element.isJsonObject()) {
            LOGGER.warn("Skipping rule #{}: rule must be a JSON object", ruleIndex);
            return null;
        }
        JsonObject object = element.getAsJsonObject();
        List<String> from = parseFrom(object.get("from"), ruleIndex);
        List<ConfigData.Zone> zones = parseZones(object.get("zones"), ruleIndex);

        if (from.isEmpty() || zones.isEmpty()) {
            LOGGER.warn("Skipping rule #{}: it needs at least one 'from' entry and one valid zone", ruleIndex);
            return null;
        }
        return new ConfigData.BiomeRule(from, zones);
    }

    private static List<String> parseFrom(JsonElement element, int ruleIndex) {
        List<String> result = new ArrayList<>();
        if (element == null) {
            return result;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            addSource(result, element.getAsString(), ruleIndex);
        } else if (element.isJsonArray()) {
            for (JsonElement entry : element.getAsJsonArray()) {
                if (entry != null && entry.isJsonPrimitive() && entry.getAsJsonPrimitive().isString()) {
                    addSource(result, entry.getAsString(), ruleIndex);
                } else {
                    LOGGER.warn("Skipping non-string 'from' entry in rule #{}", ruleIndex);
                }
            }
        } else {
            LOGGER.warn("Rule #{}: 'from' must be a string or an array of strings", ruleIndex);
        }
        return result;
    }

    private static void addSource(List<String> target, String raw, int ruleIndex) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) {
            LOGGER.warn("Skipping empty 'from' entry in rule #{}", ruleIndex);
            return;
        }
        target.add(trimmed);
    }

    private static List<ConfigData.Zone> parseZones(JsonElement element, int ruleIndex) {
        List<ConfigData.Zone> zones = new ArrayList<>();
        if (element == null || !element.isJsonArray()) {
            LOGGER.warn("Rule #{}: missing 'zones' array", ruleIndex);
            return zones;
        }

        JsonArray array = element.getAsJsonArray();
        for (int i = 0; i < array.size(); i++) {
            JsonElement zoneElement = array.get(i);
            if (zoneElement == null || !zoneElement.isJsonObject()) {
                LOGGER.warn("Skipping zone #{} in rule #{}: zone must be an object", i, ruleIndex);
                continue;
            }
            JsonObject zone = zoneElement.getAsJsonObject();
            Integer minY = readInt(zone.get("min_y"));
            Integer maxY = readInt(zone.get("max_y"));
            String to = readString(zone.get("to"));

            if (minY == null || maxY == null || to == null || to.isEmpty()) {
                LOGGER.warn("Skipping zone #{} in rule #{}: min_y, max_y and to are required", i, ruleIndex);
                continue;
            }
            if (maxY <= minY) {
                LOGGER.warn("Skipping zone #{} in rule #{}: max_y ({}) must be greater than min_y ({})", i, ruleIndex, maxY, minY);
                continue;
            }
            zones.add(new ConfigData.Zone(minY, maxY, to));
        }
        return zones;
    }

    private static boolean readBoolean(JsonElement element, boolean fallback) {
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()) {
            return element.getAsBoolean();
        }
        return fallback;
    }

    private static boolean readBooleanOr(JsonElement element, boolean fallback, String fieldName) {
        if (element == null || element.isJsonNull()) {
            return fallback;
        }
        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean()) {
            return element.getAsBoolean();
        }
        LOGGER.warn("Invalid {}; falling back to {}", fieldName, fallback);
        return fallback;
    }

    private static double readDouble(JsonElement element, double fallback) {
        if (element != null && element.isJsonPrimitive()) {
            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (primitive.isNumber()) {
                return primitive.getAsDouble();
            }
        }
        return fallback;
    }

    private static Integer readInt(JsonElement element) {
        if (element != null && element.isJsonPrimitive()) {
            JsonPrimitive primitive = element.getAsJsonPrimitive();
            if (primitive.isNumber()) {
                double value = primitive.getAsDouble();
                if (Double.isFinite(value) && value == Math.rint(value) && value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) {
                    return (int) value;
                }
            }
        }
        return null;
    }

    private static String readString(JsonElement element) {
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            return element.getAsString().trim();
        }
        return null;
    }
}
