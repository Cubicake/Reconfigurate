package games.cubi.reconfigurate;

import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.ConfigurationOptions;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ConfigValues {
    private ConfigValues() {
    }

    public static Object parseYaml(String value, ConfigurationOptions options) throws ConfigurateException {
        ConfigurationNode parsed = YamlConfigurationLoader.builder()
                .defaultOptions(options)
                .buildAndLoadString("value: " + value);
        return parsed.node("value").raw();
    }

    /** Flattens mappings into dotted paths and preserves lists as values. */
    public static Map<String, Object> flatten(ConfigurationNode root) {
        Map<String, Object> values = new LinkedHashMap<>();
        collect(root, "", values);
        return Collections.unmodifiableMap(values);
    }

    private static void collect(ConfigurationNode node, String path, Map<String, Object> values) {
        if (node.childrenMap().isEmpty() && node.childrenList().isEmpty()) {
            if (!path.isEmpty() && !node.virtual()) {
                values.put(path, node.raw());
            }
            return;
        }
        if (!node.childrenList().isEmpty()) {
            values.put(path, node.childrenList().stream().map(ConfigurationNode::raw).toList());
            return;
        }
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : node.childrenMap().entrySet()) {
            String key = String.valueOf(entry.getKey());
            collect(entry.getValue(), path.isEmpty() ? key : path + "." + key, values);
        }
    }
}
