package dev.tickstage.mobs.config;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.bukkit.configuration.InvalidConfigurationException;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.MarkedYAMLException;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.*;

public final class CatalogFiles {
    private final LoaderOptions limits = new LoaderOptions();
    private static final class Values extends SafeConstructor {
        Values(LoaderOptions options) { super(options); }
        Map<?, ?> read(MappingNode root) { return (Map<?, ?>) constructDocument(root); }
    }

    private final Values values = new Values(limits);
    private final Yaml yaml = new Yaml(values);
    private final Map<String, String> sources = new HashMap<>();
    private final Map<String, MappingNode> definitions = new HashMap<>();
    private final Map<String, String> ids = new HashMap<>();
    private MappingNode root;
    private final Map<String, MappingNode> sections = new HashMap<>();
    private int remaining = limits.getCodePointLimit();

    private CatalogFiles() {}

    public static MobCatalog load(File main) throws IOException, InvalidConfigurationException {
        return new CatalogFiles().read(main).catalog();
    }

    static MobCatalog parse(String source) throws InvalidConfigurationException {
        var files = new CatalogFiles();
        files.append("mobs.yml", source, true);
        return files.result().catalog();
    }

    public static Object exportForServer(File main) throws IOException, InvalidConfigurationException {
        var result = new CatalogFiles().read(main);
        result.catalog().validateItems();
        return result.merged();
    }

    private record Result(MobCatalog catalog, Map<?, ?> merged) {}

    private Result read(File main) throws IOException, InvalidConfigurationException {
        Path path = main.toPath().toAbsolutePath();
        append(path, true);
        Path folder = path.resolveSibling("mobs");
        if (!Files.notExists(folder, LinkOption.NOFOLLOW_LINKS)) {
            if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Expected a local directory: " + folder);
            try (var entries = Files.list(folder)) {
                for (Path file : entries.filter(CatalogFiles::isYaml).sorted().toList()) append(file, false);
            }
        }
        return result();
    }

    private Result result() throws InvalidConfigurationException {
        try {
            var merged = values.read(root);
            return new Result(new CatalogReader("root", merged).catalog(), merged);
        } catch (IllegalArgumentException | YAMLException ex) {
            String message = String.valueOf(ex.getMessage());
            int split = message.indexOf(": ");
            String field = split < 0 ? "root" : message.substring(0, split);
            throw new InvalidConfigurationException(origin(field) + ": " + message, ex);
        }
    }

    private static boolean isYaml(Path file) {
        String name = file.getFileName().toString();
        return name.endsWith(".yml") || name.endsWith(".yaml");
    }

    private void append(Path file, boolean main) throws IOException, InvalidConfigurationException {
        String label = (main ? "" : "mobs/") + file.getFileName();
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Expected a regular catalog file: " + file);
        if (Files.size(file) > 4L * remaining)
            throw new InvalidConfigurationException(label + ":1: root: catalog too large");
        append(label, Files.readString(file), main);
    }

    private void append(String label, String source, boolean main) throws InvalidConfigurationException {
        remaining -= source.codePointCount(0, source.length());
        if (remaining < 0) throw new InvalidConfigurationException(label + ":1: root: catalog too large");
        Node node;
        try {
            node = yaml.compose(new StringReader(source));
        } catch (YAMLException ex) {
            int line = ex instanceof MarkedYAMLException marked && marked.getProblemMark() != null
                    ? marked.getProblemMark().getLine() + 1 : 1;
            throw new InvalidConfigurationException(label + ":" + line + ": root: " + ex.getMessage(), ex);
        }
        if (!(node instanceof MappingNode document))
            throw new InvalidConfigurationException(label + ":1: root: expected a mapping");
        index(label, "root", node);
        if (main) root = document;
        boolean found = false;
        for (NodeTuple section : document.getValue()) {
            String key = ((ScalarNode) section.getKeyNode()).getValue();
            if (!Set.of("mobs", "lootTables", "spawns").contains(key)) {
                if (!main) throw error(label, section.getKeyNode(), "root." + key, "expected mobs, lootTables or spawns");
                continue;
            }
            found = true;
            if (!(section.getValueNode() instanceof MappingNode templates))
                throw error(label, section.getKeyNode(), "root." + key, "expected a mapping");
            for (NodeTuple template : templates.getValue()) {
                String id = ((ScalarNode) template.getKeyNode()).getValue();
                String location = at(label, template.getKeyNode());
                String previous = ids.putIfAbsent(key + "/" + id, location);
                if (previous != null) throw error(label, template.getKeyNode(), "root." + key + "." + id,
                        "duplicate " + (key.equals("mobs") ? "template" : key) + ", first defined at " + previous);
                if (key.equals("mobs") && template.getValueNode() instanceof MappingNode fields) definitions.put(id, fields);
            }
            var existing = sections.putIfAbsent(key, templates);
            if (existing == null) {
                if (!main) root.getValue().add(section);
            } else {
                existing.getValue().addAll(templates.getValue());
            }
        }
        if (!found && !main) throw error(label, node, "root.mobs", "missing fragment sections");
    }

    private static String at(String label, Node node) {
        return label + ":" + (node.getStartMark().getLine() + 1);
    }

    private static InvalidConfigurationException error(String label, Node node, String field, String message) {
        return new InvalidConfigurationException(at(label, node) + ": " + field + ": " + message);
    }

    private void index(String label, String path, Node node) throws InvalidConfigurationException {
        if (node.getAnchor() != null) throw error(label, node, path, "anchors are not allowed");
        sources.putIfAbsent(path, at(label, node));
        if (node instanceof MappingNode map && Tag.MAP.equals(node.getTag())) {
            var seen = new HashSet<String>();
            for (NodeTuple pair : map.getValue()) {
                if (!(pair.getKeyNode() instanceof ScalarNode key) || !Tag.STR.equals(key.getTag())
                        || key.getAnchor() != null || key.getValue().isBlank()
                        || key.getValue().contains("/") || key.getValue().equals("=="))
                    throw error(label, pair.getKeyNode(), path, "expected a text key");
                String child = path + "." + key.getValue();
                if (!seen.add(key.getValue())) throw error(label, key, child, "duplicate key");
                sources.putIfAbsent(child, at(label, key));
                index(label, child, pair.getValueNode());
            }
        } else if (node instanceof SequenceNode list && Tag.SEQ.equals(node.getTag())) {
            int i = 0;
            for (Node item : list.getValue()) index(label, path + "[" + i++ + "]", item);
        } else if (!(node instanceof ScalarNode) || !Set.of(Tag.STR, Tag.INT, Tag.FLOAT, Tag.BOOL).contains(node.getTag())) {
            throw error(label, node, path, "unexpected value or null");
        }
    }

    private String origin(String field) {
        if (sources.containsKey(field)) return sources.get(field);
        if (field.startsWith("root.mobs.")) {
            String name = field.substring("root.mobs.".length());
            int dot = name.lastIndexOf('.');
            while (dot > 0 && !ids.containsKey("mobs/" + name.substring(0, dot))) dot = name.lastIndexOf('.', dot - 1);
            if (dot > 0) {
                String id = name.substring(0, dot);
                String tail = name.substring(dot);
                for (int depth = 0; depth < 16 && definitions.containsKey(id); depth++) {
                    String parent = null;
                    for (var pair : definitions.get(id).getValue()) {
                        String key = ((ScalarNode) pair.getKeyNode()).getValue();
                        if (key.equals("extends") && pair.getValueNode() instanceof ScalarNode value)
                            parent = value.getValue();
                        if (tail.equals("." + key) || tail.startsWith("." + key + ".") || tail.startsWith("." + key + "["))
                            return nearest("root.mobs." + id + tail);
                    }
                    id = parent;
                }
            }
        }
        return nearest(field);
    }

    private String nearest(String path) {
        while (!sources.containsKey(path)) {
            int end = Math.max(path.lastIndexOf('.'), path.lastIndexOf('['));
            if (end < 0) return sources.get("root");
            path = path.substring(0, end);
        }
        return sources.get(path);
    }
}
