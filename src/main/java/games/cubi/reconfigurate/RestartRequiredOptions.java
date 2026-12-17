package games.cubi.reconfigurate;

import games.cubi.reconfigurate.annotations.RestartRequired;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.CommentedConfigurationNode;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.ConfigurationOptions;
import org.spongepowered.configurate.NodePath;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.FieldData;
import org.spongepowered.configurate.objectmapping.ObjectMapper;
import org.spongepowered.configurate.serialize.SerializationException;

import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Finds restart requirements in mapped config records and compares their typed values. */
public final class RestartRequiredOptions<T extends Record> {
    private static final String RESTART_NOTICE = "Changing this setting requires a restart.";
    private final List<Option> options;

    public RestartRequiredOptions(Class<T> recordType, ObjectMapper.Factory mapper, ConfigurationOptions configurationOptions) {
        List<Option> discovered = new ArrayList<>();
        try {
            collect(recordType, null, BasicConfigurationNode.root(configurationOptions), List.of(), discovered, mapper);
        } catch (SerializationException e) {
            throw new ConfigLoadException("Could not discover restart requirements for " + recordType.getName(), e);
        }
        options = List.copyOf(discovered);
    }

    /** Returns the path of the first changed restart-required option, or null if they all match. */
    public String firstChanged(T startup, T next) {
        for (Option option : options) {
            if (!Objects.equals(option.read(startup), option.read(next))) {
                return Arrays.stream(option.path().array()).map(Object::toString).collect(Collectors.joining("."));
            }
        }
        return null;
    }

    public void addComments(CommentedConfigurationNode defaults) {
        for (Option option : options) {
            CommentedConfigurationNode node = defaults.node(option.path().array());
            String comment = node.comment();
            node.comment(comment == null || comment.isBlank() ? RESTART_NOTICE : comment.stripTrailing() + "\n" + RESTART_NOTICE);
        }
    }

    private static void collect(Class<?> recordType, Class<?> enclosingRecord, ConfigurationNode node, List<Method> parentAccessors, List<Option> options, ObjectMapper.Factory mapper) throws SerializationException {
        Map<String, RecordComponent> components = new HashMap<>();
        for (RecordComponent component : recordType.getRecordComponents()) {
            components.put(component.getName(), component);
        }

        for (FieldData<?, ?> field : mapper.get(recordType).fields()) {
            ConfigurationNode fieldNode = field.resolveNode(node);
            if (fieldNode == null) {
                continue;
            }
            RecordComponent component = components.get(field.name());
            List<Method> accessors = new ArrayList<>(parentAccessors);
            Method accessor = component.getAccessor();
            accessor.trySetAccessible();
            accessors.add(accessor);

            RestartRequired requirement = component.getAnnotation(RestartRequired.class);
            if (requirement != null && appliesTo(requirement, enclosingRecord)) {
                options.add(new Option(fieldNode.path(), List.copyOf(accessors)));
            }

            Class<?> fieldType = component.getType();
            if (fieldType.isRecord() && fieldType.isAnnotationPresent(ConfigSerializable.class)) {
                collect(fieldType, recordType, fieldNode, accessors, options, mapper);
            }
        }
    }

    private static boolean appliesTo(RestartRequired requirement, Class<?> enclosingRecord) {
        Class<?>[] scope = requirement.onlyIn();
        return scope.length == 0 || Arrays.asList(scope).contains(enclosingRecord);
    }

    private record Option(NodePath path, List<Method> accessors) {
        private Object read(Record root) {
            Object value = root;
            try {
                for (Method accessor : accessors) {
                    if (value == null) {
                        return null;
                    }
                    value = accessor.invoke(value);
                }
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Could not read restart-required option at " + path, exception);
            }
            return value;
        }
    }
}
