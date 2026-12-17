package games.cubi.reconfigurate;

import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationOptions;
import org.spongepowered.configurate.loader.ConfigurationLoader;
import org.spongepowered.configurate.loader.HeaderMode;
import org.spongepowered.configurate.serialize.SerializationException;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.function.Function;

/** Loads a configuration, creates default nodes, and saves through a temporary file. */
public final class ConfigFile {
    private final Path dataFolder;
    private final Path configPath;
    private final Function<Path, ? extends ConfigurationLoader<CommentedConfigurationNode>> loaderFactory;
    private final ConfigurationLoader<CommentedConfigurationNode> loader;

    /** The loader factory must use the same format for the target file and temporary save paths. */
    public ConfigFile(Path configPath, Function<Path, ? extends ConfigurationLoader<CommentedConfigurationNode>> loaderFactory) {
        this.configPath = Objects.requireNonNull(configPath, "configPath").toAbsolutePath();
        dataFolder = this.configPath.getParent();
        this.loaderFactory = Objects.requireNonNull(loaderFactory, "loaderFactory");
        loader = loaderFactory.apply(this.configPath);
    }

    public static ConfigFile yaml(Path configPath, ConfigurationOptions options) {
        return new ConfigFile(configPath, path -> YamlConfigurationLoader.builder()
                .path(path)
                .nodeStyle(NodeStyle.BLOCK)
                .headerMode(HeaderMode.PRESERVE)
                .defaultOptions(options)
                .build());
    }

    public <T> CommentedConfigurationNode createDefaultNode(Class<T> type, T value) {
        CommentedConfigurationNode defaults = loader.createNode();
        try {
            defaults.set(type, value);
        } catch (SerializationException e) {
            throw new ConfigLoadException("Code-defined configuration defaults could not be serialized", e);
        }
        return defaults;
    }

    public CommentedConfigurationNode load() {
        try {
            Files.createDirectories(dataFolder);
            return Files.exists(configPath) ? loader.load() : loader.createNode();
        } catch (IOException e) {
            throw new ConfigLoadException("Failed to load " + configPath.getFileName(), e);
        }
    }

    public void save(CommentedConfigurationNode node) {
        Path temporaryPath = null;
        try {
            temporaryPath = Files.createTempFile(dataFolder, "config-", ".tmp");
            loaderFactory.apply(temporaryPath).save(node);
            try {
                Files.move(temporaryPath, configPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporaryPath, configPath, StandardCopyOption.REPLACE_EXISTING);
            }
            temporaryPath = null;
        } catch (IOException e) {
            throw new ConfigLoadException("Failed to save " + configPath.getFileName(), e);
        } finally {
            if (temporaryPath != null) {
                try {
                    Files.deleteIfExists(temporaryPath);
                } catch (IOException ignored) {
                }
            }
        }
    }
}
