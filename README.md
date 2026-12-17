# Reconfigurate

Reconfigurate builds on Configurate’s record mapper and node API. It adds strict serializers, default-backed repairs, schema migration callbacks, list-entry comments, and restart checks. This guide uses Java 21, Gradle 9, and Geyser’s Configurate YAML 4.3.0.
Reconfigurate is a project which originated as part of [RaycastedAntiESP](https://github.com/Cubicake/RaycastedAntiESP) but was partitioned out for use in other projects. RaycastedAntiESP is still the main consumer.

Note that the following docs were written by an LLM but have been read and edited by a human.

## Add it to a project

From the root of your project, add the submodule. Run `git init` first for a new Git repository.

```sh
git submodule add https://github.com/Cubicake/Reconfigurate.git reconfigurate
```

Create or update your root `settings.gradle.kts`.

```kotlin
rootProject.name = "reconfigurate-example"
include("reconfigurate")
```

To use an existing local checkout, add `project(":reconfigurate").projectDir = file("../Reconfigurate")` after `include` and adjust the path.

Create a root `build.gradle.kts` for the example application. Reconfigurate uses compile-only dependencies, so the application supplies Geyser’s YAML loader and its matching Configurate core at runtime.

```kotlin
plugins {
    application
}

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/") {
        content { includeGroup("org.geysermc.configurate") }
    }
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

dependencies {
    implementation(project(":reconfigurate"))
    implementation("org.geysermc.configurate:configurate-yaml:4.3.0")
}

application {
    mainClass = "Example"
}
```

After cloning a project that uses the submodule, run `git submodule update --init --recursive` to check out the pinned revision.

## Load a config

Save this as `src/main/java/Example.java`.

```java
import games.cubi.reconfigurate.ConfigCandidate;
import games.cubi.reconfigurate.ConfigFile;
import games.cubi.reconfigurate.ConfigMapper;
import games.cubi.reconfigurate.annotations.ConfigRange;
import org.spongepowered.configurate.ConfigurationOptions;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.NodePath;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Comment;

import java.nio.file.Path;

public final class Example {
    @ConfigSerializable
    public record AppConfig(
            @Comment("Number of worker threads.")
            @ConfigRange(min = 1, max = 16)
            int workerCount,
            boolean verbose
    ) {}

    public static void main(String[] args) throws ConfigurateException {
        var mapper = ConfigMapper.mapperBuilder().build();
        var serializers = ConfigMapper.serializerBuilder().registerAnnotatedObjects(mapper).build();
        var options = ConfigurationOptions.defaults().serializers(serializers).shouldCopyDefaults(true);

        var file = ConfigFile.yaml(Path.of("config.yml"), options);
        var defaults = file.createDefaultNode(AppConfig.class, new AppConfig(4, false));
        var candidate = new ConfigCandidate(file.load(), defaults);
        AppConfig config = candidate.read(NodePath.path(), AppConfig.class);

        if (candidate.isDirty()) {
            file.save(candidate.node());
        }
        System.out.println(config);
    }
}
```

Run `gradle run`. If the project has a wrapper, use `./gradlew run` or `.\gradlew.bat run` on Windows. The first run writes `config.yml` with `worker-count: 4` and `verbose: false`. Change `worker-count` to `99` and run again to see it restored to `4`.

## What Reconfigurate adds

The Reconfigurate annotations live in `games.cubi.reconfigurate.annotations`.

### Strict values and mapper annotations

- `ConfigMapper.serializerBuilder()` registers strict serializers for strings, booleans, and `byte`, `short`, and `int` values, including boxed types. Quoted numbers and booleans stay strings. Integer fields require a whole number in range.
 A lot of yaml's famed unusual parsing is gone - it works as you would intuitively expect now.
- `ConfigMapper.mapperBuilder()` enables `@ConfigRange` for inclusive integer bounds on mapped fields. The quick start uses `@ConfigRange(min = 1, max = 16)` on `workerCount`.
- `@ListEntryComments` adds comments to matching serialized string entries. Generated comments follow values when the list is reordered, and existing entry comments take precedence. Geyser’s YAML loader writes these comments to disk.

```java
@ConfigSerializable
public record ServerConfig(
        @ListEntryComments(@ListEntryComments.Entry(value = "local", comment = "Use the bundled server."))
        List<String> servers
) {}
```

Use `ConfigMapper.enumSerializer(Mode::fromConfigName, Mode::configName)` with `registerExact(Mode.class, ...)` on the serializer builder to accept custom names or aliases and write a canonical name. The parser returns `null` for an unsupported name. For command completion, an enum can implement `ConfigEnum.getValues()` with its accepted names and call `register()` on one constant. `ConfigEnum.getAllValues()` returns the names from the registry. Config records can also implement the `Config` marker interface.

### File handling, defaults, and repair

`ConfigFile.yaml(path, options)` configures Geyser’s loader to use block-style YAML and preserve the header. `createDefaultNode` serializes a supplied default record. `load()` creates an empty node for a missing file, and `save()` writes through a temporary file before replacing the original. Pass a loader factory to `new ConfigFile(path, loaderFactory)` to supply your own loader. The factory receives both the destination and temporary save paths.

`ConfigCandidate` fills missing values and comments from the default node. On a typed `read`, it replaces invalid values with available defaults and retries. Use `candidate.repairs()` for the path, reason, and replacement. Use `candidate.setRaw(path, value)` to update a value and track the change, or call `markDirty()` after editing `candidate.node()` directly.

For a rule involving two fields, pass a validator to `read`. Each violation names the field to reset using its path from the root. An empty list accepts the config.

```java
AppConfig config = candidate.read(NodePath.path(), AppConfig.class, value -> {
    if (value.verbose() && value.workerCount() > 8) {
        return List.of(new ConfigCandidate.Violation(
                NodePath.path("worker-count"),
                "verbose mode supports at most 8 workers"
        ));
    }
    return List.of();
});
```

### Migrations

Pass `ConfigCandidate.Migration` callbacks when you construct the candidate. They run in order before defaults are merged. Return `true` when a callback changes the node so the candidate is marked dirty. This example renames a legacy key and preserves an existing value under the new key.

```java
var candidate = new ConfigCandidate(file.load(), defaults, node -> {
    var oldKey = node.node("workers");
    if (oldKey.virtual()) {
        return false;
    }
    var newKey = node.node("worker-count");
    if (newKey.virtual()) {
        newKey.from(oldKey);
    }
    oldKey.raw(null);
    return true;
});
```

### Restart requirements

Add `@RestartRequired` to a record component such as `workerCount`. Create `RestartRequiredOptions` with the same mapper and options used to load the config. Call `addComments(defaults)` once on a fresh default node before creating the candidate to include restart notices in the saved file.

```java
var restartOptions = new RestartRequiredOptions<>(AppConfig.class, mapper, options);
restartOptions.addComments(defaults);
```

Keep the typed config from startup. Before applying a reload, call `restartOptions.firstChanged(startupConfig, reloadedConfig)`. It returns the first changed restart-required path or `null` when all such options match. Your application decides whether to apply or defer the reload. Use `onlyIn` on the annotation to limit it to specific enclosing record types when reusing a nested record.

### YAML values and dotted paths

`ConfigValues.parseYaml` parses a YAML fragment for an edit, and `ConfigValues.flatten` returns a read-only map of dotted paths for display. Lists stay together as values in that map.

```java
Object value = ConfigValues.parseYaml("true", options);
candidate.setRaw(NodePath.path("verbose"), value);
var valuesByPath = ConfigValues.flatten(candidate.node());
```

## Wiring for libraries and plugins

- In a Gradle `java-library` project, use `api(project(":reconfigurate"))` when your public types expose Reconfigurate types. This puts Reconfigurate on downstream compile classpaths.
- If Paper supplies Geyser’s YAML loader, use the server copy at runtime. On older Paper, a `paper-plugin-loader` in `plugin.yml` can resolve `org.geysermc.configurate:configurate-yaml:4.3.0` from Paper’s Maven repository. Exclude its transitive `org.geysermc.configurate:configurate-core` dependency to use the server’s compatible core.
- For a shaded Paper plugin, include Reconfigurate in the plugin JAR. If Shadow uses an include list, add `project(":reconfigurate")` to it.
