package dev.tickstage.mobs.config;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CatalogFilesTest {
    @TempDir Path root;
    private Path main;
    private Path folder;

    @BeforeEach void setup() throws IOException {
        main = Files.writeString(root.resolve("mobs.yml"), "mobs:\n  guard: {entity: HUSK}\n");
        folder = root.resolve("mobs");
    }

    private void fragment(String name, String yaml) throws IOException {
        Files.createDirectories(folder);
        Files.writeString(folder.resolve(name), yaml);
    }

    private String failure() {
        return assertThrows(InvalidConfigurationException.class, () -> CatalogFiles.load(main.toFile())).getMessage();
    }

    @Test void standaloneUsesTheSameValidationAsTextAndReportsLineNumbers() throws Exception {
        assertEquals(MobCatalog.parse(Files.readString(main)), CatalogFiles.load(main.toFile()));
        Files.writeString(main, "mobs:\n  guard:\n    entity: HUSK\n    damage: -1\n");
        String error = failure();
        assertTrue(error.contains("mobs.yml:4: root.mobs.guard.damage"), error);
    }

    @Test void resolvesAndExportsCrossFileReferencesWithoutFlatteningDefinitions() throws Exception {
        Files.writeString(main, """
                mobs:
                  child: {extends: 'x:mid'}
                spawns:
                  spot: {mob: x:mid, world: world, x: 1, y: 2, z: 0}
                """);
        fragment("z.yml", "mobs:\n  base: {entity: HUSK, health: 80}\n");
        fragment("a.yaml", "mobs:\n  x:mid: {extends: base, damage: 12, name: 'true'}\n");
        fragment("ignore.txt", "invalid yaml: [");
        var result = CatalogFiles.load(main.toFile());
        assertEquals(List.of("child","x:mid","base"), List.copyOf(result.mobs().keySet()));
        assertEquals(80, result.mobs().get("child").health());
        assertEquals(12, result.mobs().get("child").damage());
        assertEquals("x:mid", result.spawns().get("spot").mob());
        Object raw = CatalogFiles.exportForServer(main.toFile());
        var json = JsonParser.parseString(new Gson().toJson(raw)).getAsJsonObject().getAsJsonObject("mobs");
        assertEquals("x:mid", json.getAsJsonObject("child").get("extends").getAsString());
        assertFalse(json.getAsJsonObject("child").has("entity"));
        assertTrue(json.getAsJsonObject("x:mid").getAsJsonPrimitive("name").isString());
        assertEquals(result, MobCatalog.parse(new org.yaml.snakeyaml.Yaml().dump(raw)));
    }

    @Test void templatesCanLiveOnlyInFragments() throws Exception {
        Files.writeString(main, "budget: {maxDecisions: 17}\n");
        fragment("standalone.yml", "mobs: {standalone: {entity: HUSK}}");
        assertTrue(CatalogFiles.load(main.toFile()).mobs().containsKey("standalone"));
        Files.writeString(main, "mobs: {}\n");
        assertTrue(CatalogFiles.load(main.toFile()).mobs().containsKey("standalone"));
    }

    @Test void duplicateTemplateListsBothOriginsAndFailsExport() throws Exception {
        fragment("duplicate.yml", "# comment\nmobs:\n  guard: {entity: HUSK}");
        String error = failure();
        assertTrue(error.contains("mobs/duplicate.yml:3: root.mobs.guard"), error);
        assertTrue(error.contains("mobs.yml:2"), error);
        assertThrows(InvalidConfigurationException.class, () -> CatalogFiles.exportForServer(main.toFile()));
    }

    @Test void invalidInheritedListPropertyPointsToParentSource() throws Exception {
        Files.writeString(main, "mobs: {child: {extends: demo:base.v1}}");
        fragment("base.yaml", """
                mobs:
                  demo:base.v1:
                    entity: HUSK
                    phases:
                      - id: one
                        threshold: 2
                """);
        String error = failure();
        assertTrue(error.contains("mobs/base.yaml:6:"), error);
        assertTrue(error.contains("phases[0].threshold"), error);
    }

    @Test void missingFieldFallsBackToClosestAuthoredSection() throws Exception {
        fragment("bad.yml", "mobs:\n  bad:\n    health: 60\n");
        String error = failure();
        assertTrue(error.contains("mobs/bad.yml:2: root.mobs.bad.entity"), error);
    }

    @Test void unknownKeysAndDuplicatesRetainSourceLine() throws Exception {
        fragment("bad.yml", "mobs:\n  bad:\n    entity: HUSK\n    entity: HUSK\n");
        assertTrue(failure().contains("mobs/bad.yml:4: root.mobs.bad.entity"));
        fragment("bad.yml", "mobs:\n  bad:\n    entity: HUSK\n    misspelling: 1\n");
        assertTrue(failure().contains("mobs/bad.yml:4: root.mobs.bad.misspelling"));
    }

    @Test void rejectsNonTemplateSectionsSyntaxErrorsAliasesAndUnsafeTags() throws Exception {
        for (String yaml : List.of("mobs: {}\nbudget: {}", "{}", "mobs: [", "mobs: []",
                "mobs: {enemy: &x {entity: HUSK}, other: *x}", "mobs: {enemy: {entity: HUSK, name: ~}}",
                "mobs: {enemy: !!java.util.HashMap {entity: HUSK}}", "mobs: {enemy: {==: Test}}",
                "mobs: {enemy: {entity: HUSK}}\n---\nmobs: {}")) {
            fragment("bad.yml", yaml);
            assertTrue(failure().contains("mobs/bad.yml:"), yaml);
        }
    }

    @Test void ignoresNestedFilesAndRefusesSymlinkedFragments() throws Exception {
        Files.createDirectories(folder.resolve("nested"));
        Files.writeString(folder.resolve("nested/bad.yml"), "not: [");
        assertEquals(1, CatalogFiles.load(main.toFile()).mobs().size());
        Files.createSymbolicLink(folder.resolve("linked.yml"), main);
        assertThrows(IOException.class, () -> CatalogFiles.load(main.toFile()));
    }
    @Test void standaloneAndDirectoryInputsRejectUnsafeNodesBeforeConstruction() throws Exception {
        for (String field : List.of("name: !!java.lang.String x", "name: &name value", "&alias name: value",
                "name: !!timestamp 2002-12-14", "name: !!binary eA==", "==: unsafe", "a/b: value", "name: null")) {
            String source = "mobs: {test: {entity: HUSK, " + field + "}}";
            Files.writeString(main, source);
            assertEquals(failure(), assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(source)).getMessage());
        }
    }

    @Test void literalKeysAndQuotedYamlNumbersSurviveSinglePassExport() throws Exception {
        Files.writeString(main, "mobs: {unit.v1: {entity: HUSK, name: '0004', health: 0x20}}");
        fragment("one.yml", "mobs: {demo:child.v2: {extends: unit.v1, name: 'yes'}}");
        var raw = JsonParser.parseString(new Gson().toJson(CatalogFiles.exportForServer(main.toFile())))
                .getAsJsonObject().getAsJsonObject("mobs");
        assertEquals("0004", raw.getAsJsonObject("unit.v1").get("name").getAsString());
        assertEquals("yes", raw.getAsJsonObject("demo:child.v2").get("name").getAsString());
        assertEquals(32, CatalogFiles.load(main.toFile()).mobs().get("demo:child.v2").health());
    }
}
