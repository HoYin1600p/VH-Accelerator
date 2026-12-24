package dev.hoyin1600p.vhaccelerator.backport.modernfix.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.packs.PackType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Files added after a tree was built are invisible to it, which is how these
 * tests observe whether a root has been walked.
 */
final class ImmutablePathPackIndexSplitTest {
    @TempDir
    Path temporaryDirectory;

    private final List<FileSystem> open = new ArrayList<>();

    @BeforeEach
    void reset() {
        ImmutablePathPackIndex.resetSharedStateForTesting();
    }

    @AfterEach
    void close() throws Exception {
        ImmutablePathPackIndex.resetSharedStateForTesting();
        for (FileSystem fileSystem : this.open) {
            fileSystem.close();
        }
    }

    @Test
    void clientQueriesDoNotWalkData() throws Exception {
        Path root = jar("client.jar");
        write(root, "assets/demo/models/a.json");
        write(root, "data/demo/recipes/a.json");
        ImmutablePathPackIndex index = index(root);

        assertTrue(index.hasResource("assets/demo/models/a.json"));
        assertNull(index.cachedNamespaces(PackType.SERVER_DATA));

        write(root, "data/demo/recipes/late.json");
        assertTrue(index.hasResource("data/demo/recipes/late.json"));
        assertEquals(Set.of("demo"), index.cachedNamespaces(PackType.SERVER_DATA));
    }

    @Test
    void dataQueriesDoNotWalkAssets() throws Exception {
        Path root = jar("data.jar");
        write(root, "assets/demo/models/a.json");
        write(root, "data/demo/recipes/a.json");
        ImmutablePathPackIndex index = index(root);

        assertTrue(index.hasResource("data/demo/recipes/a.json"));
        assertNull(index.cachedNamespaces(PackType.CLIENT_RESOURCES));

        write(root, "assets/demo/models/late.json");
        assertTrue(index.hasResource("assets/demo/models/late.json"));
    }

    @Test
    void repeatedPacksReuseTheTreeOfTheSameRoot() throws Exception {
        Path root = jar("shared.jar");
        write(root, "assets/demo/models/a.json");
        assertTrue(index(root).hasResource("assets/demo/models/a.json"));
        write(root, "assets/demo/models/late.json");

        ImmutablePathPackIndex repeated = index(root);
        assertEquals(Set.of("demo"), repeated.cachedNamespaces(PackType.CLIENT_RESOURCES));
        assertFalse(repeated.hasResource("assets/demo/models/late.json"));
    }

    @Test
    void equalPathsInDifferentArchivesAreNotShared() throws Exception {
        Path first = jar("first.jar");
        Path second = jar("second.jar");
        write(first, "assets/demo/models/first.json");
        write(second, "assets/demo/models/second.json");

        assertTrue(index(first).hasResource("assets/demo/models/first.json"));
        ImmutablePathPackIndex other = index(second);
        assertFalse(other.hasResource("assets/demo/models/first.json"));
        assertTrue(other.hasResource("assets/demo/models/second.json"));
    }

    @Test
    void prewarmBuildsOnlyTheTypesInUse() throws Exception {
        Path root = jar("prewarm.jar");
        write(root, "assets/demo/models/a.json");
        write(root, "data/demo/recipes/a.json");
        ImmutablePathPackIndex index = index(root);

        assertFalse(ImmutablePathPackIndex.noteDemand(PackType.CLIENT_RESOURCES));
        index.prewarm();
        assertNotNull(index.cachedNamespaces(PackType.CLIENT_RESOURCES));
        assertNull(index.cachedNamespaces(PackType.SERVER_DATA));

        assertTrue(ImmutablePathPackIndex.noteDemand(PackType.SERVER_DATA));
        assertFalse(ImmutablePathPackIndex.noteDemand(PackType.SERVER_DATA));
        index.prewarm();
        assertNotNull(index.cachedNamespaces(PackType.SERVER_DATA));
    }

    private Path jar(String name) throws Exception {
        Path archive = this.temporaryDirectory.resolve(name);
        FileSystem fileSystem = FileSystems.newFileSystem(
                URI.create("jar:" + archive.toUri()), Map.of("create", "true"));
        this.open.add(fileSystem);
        return fileSystem.getPath("/");
    }

    private static ImmutablePathPackIndex index(Path root) {
        ImmutablePathPackIndex index = ImmutablePathPackIndex.create(root, paths -> {
            Path resolved = root;
            for (String path : paths) {
                resolved = resolved.resolve(path);
            }
            return resolved;
        });
        assertNotNull(index);
        return index;
    }

    private static void write(Path root, String path) throws Exception {
        Path target = root.resolve(path);
        Files.createDirectories(target.getParent());
        Files.writeString(target, "{}");
    }
}
