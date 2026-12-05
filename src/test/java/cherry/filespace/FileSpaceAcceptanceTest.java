/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package cherry.filespace;

import cherry.filespace.config.BaseDirectory;
import cherry.filespace.config.FileSpacesConfig;
import cherry.filespace.config.SharedSpaceDefinition;
import cherry.filespace.config.SpaceDefinition;
import cherry.filespace.config.TransferAction;
import cherry.filespace.config.TransferRule;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class FileSpaceAcceptanceTest {
    @TempDir Path base;
    FileSpaces fileSpaces;
    Path aRoot;

    @BeforeEach
    void initialize() {
        var config = new FileSpacesConfig(
                List.of(new BaseDirectory("app", base)),
                List.of(SpaceDefinition.temp("app", "temp"),
                        SpaceDefinition.function("A", "app", "A"),
                        SpaceDefinition.function("B", "app", "B"),
                        SpaceDefinition.function("C", "app", "C")),
                List.of(TransferRule.of("A", "B", TransferAction.COPY)),
                List.of(new SharedSpaceDefinition("shared", "app", "shared", Set.of("A", "B"))));
        fileSpaces = FileSpaces.initialize(config);
        aRoot = base.resolve("A");
    }

    @Test
    void rejectsTraversalAndRevalidatesUntrustedPathsBeforeUse() throws Exception {
        try (FileSpaceManager manager = fileSpaces.openManager()) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                Space space = manager.currentSpace();
                for (String value : List.of("../", "../secret", "../../outside", "a/../../secret",
                        "..", "/etc/passwd", "/", "//server/share", "a/../b", "./a", "a//b",
                        "a/", "a\\b", ".", "a/..", "a/.", "a\0b", ".FILESPACE-TMP-x")) {
                    assertThrows(InvalidSpacePathException.class, () -> space.path(value), value);
                    assertThrows(InvalidSpacePathException.class, () -> space.rootPath().resolve(value), value);
                    SpacePath forged = new SpacePathSupport.DefaultSpacePath(space, value);
                    assertThrows(InvalidSpacePathException.class, () -> manager.delete(forged), value);
                    assertThrows(InvalidSpacePathException.class, () -> manager.write(forged, new byte[0], true), value);
                }
                for (String encoded : List.of("%2e%2e%2fsecret", "%2e%2e/%2e%2e/outside",
                        "..%2f..%2fsecret", "%2e%2e%5csecret")) {
                    assertThrows(InvalidSpacePathException.class,
                            () -> space.path(URLDecoder.decode(encoded, StandardCharsets.UTF_8)));
                }
                assertEquals("a..b/.hidden/c...", space.path("a..b/.hidden/c...").relativePath());
                manager.write(space.path("keep"), new byte[] {1}, false);
                assertThrows(SpaceAccessDeniedException.class, () -> manager.delete(space.rootPath()));
                assertThrows(SpaceAccessDeniedException.class,
                        () -> manager.move(space.rootPath(), space.path("root-moved")));
                assertArrayEquals(new byte[] {1}, manager.readAllBytes(space.path("keep")));
            });
        }
    }

    @Test
    void blocksSymlinkEscapesButDeletesLinksAndAllowsInternalLinks() throws Exception {
        Path outside = Files.createDirectory(base.resolve("outside"));
        Path secret = Files.writeString(outside.resolve("secret"), "secret");
        Files.createSymbolicLink(aRoot.resolve("external-file"), secret);
        Files.createSymbolicLink(aRoot.resolve("external-dir"), outside);
        Files.createSymbolicLink(aRoot.resolve("dangling"), outside.resolve("absent"));
        Files.writeString(aRoot.resolve("inside"), "inside");
        Files.createDirectory(aRoot.resolve("inside-dir"));
        Files.createSymbolicLink(aRoot.resolve("inside-link"), Path.of("inside"));
        Files.createSymbolicLink(aRoot.resolve("inside-dir-link"), Path.of("inside-dir"));
        try (FileSpaceManager manager = fileSpaces.openManager()) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                Space a = manager.currentSpace();
                for (String unsafe : List.of("external-file", "external-dir/secret",
                        "external-dir/sub/new", "dangling")) {
                    assertThrows(SpaceAccessDeniedException.class, () -> manager.readAllBytes(a.path(unsafe)));
                    assertThrows(SpaceAccessDeniedException.class, () -> manager.write(a.path(unsafe), new byte[] {2}, true));
                    assertThrows(SpaceAccessDeniedException.class, () -> manager.newOutputStream(a.path(unsafe), false));
                }
                assertThrows(SpaceAccessDeniedException.class, () -> manager.listFiles(a.path("external-dir")));
                assertThrows(SpaceAccessDeniedException.class, () -> manager.delete(a.path("external-dir/secret")));
                assertThrows(SpaceAccessDeniedException.class,
                        () -> manager.copy(a.path("external-file"), a.path("copied")));
                assertEquals("inside", new String(manager.readAllBytes(a.path("inside-link")), StandardCharsets.UTF_8));
                manager.write(a.path("inside-link"), new byte[] {7}, true);
                assertArrayEquals(new byte[] {7}, manager.readAllBytes(a.path("inside")));
                assertTrue(manager.listFiles(a.path("inside-dir-link")).isEmpty());
                manager.delete(a.path("external-file"));
                manager.delete(a.path("external-dir"));
            });
        }
        assertEquals("secret", Files.readString(secret));
        assertTrue(Files.isSymbolicLink(aRoot.resolve("inside-link")));
        assertFalse(Files.exists(aRoot.resolve("external-file"), LinkOption.NOFOLLOW_LINKS));
        assertFalse(Files.exists(aRoot.resolve("external-dir"), LinkOption.NOFOLLOW_LINKS));
    }

    @Test
    void transfersObeyDirectionalRulesSharedMembershipAndTempOwnership() {
        try (FileSpaceManager manager = fileSpaces.openManager(); FileSpaceManager other = fileSpaces.openManager()) {
            TempSpace ownTemp = manager.createTempSpace();
            TempSpace foreignTemp = other.createTempSpace();
            manager.write(ownTemp.path("unbound"), new byte[] {9}, false);
            assertThrows(SpaceAccessDeniedException.class, () -> manager.readAllBytes(foreignTemp.path("x")));
            assertThrows(SpaceAccessDeniedException.class,
                    () -> manager.listFiles(manager.sharedSpace("shared").rootPath()));
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                Space a = manager.currentSpace();
                Space b = manager.space("B");
                Space shared = manager.sharedSpace("shared");
                manager.copy(ownTemp.path("unbound"), a.path("local"));
                manager.copy(a.path("local"), b.path("permitted"));
                assertThrows(SpaceAccessDeniedException.class, () -> manager.move(a.path("local"), b.path("move")));
                assertThrows(SpaceAccessDeniedException.class, () -> manager.readAllBytes(b.path("permitted")));
                assertEquals(1, manager.listFiles(b.rootPath()).size());
                manager.copy(a.path("local"), shared.path("shared-file"));
                assertThrows(SpaceAccessDeniedException.class,
                        () -> manager.copy(foreignTemp.path("x"), shared.path("foreign")));
            });
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "B").run(() -> {
                assertArrayEquals(new byte[] {9}, manager.readAllBytes(new SharedSpace("shared").path("shared-file")));
                assertThrows(SpaceAccessDeniedException.class,
                        () -> manager.copy(manager.currentSpace().path("permitted"), manager.space("A").path("reverse")));
            });
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "C").run(() -> {
                SpaceAccessDeniedException e = assertThrows(SpaceAccessDeniedException.class,
                        () -> manager.listFiles(new SharedSpace("shared").rootPath()));
                assertEquals("共用領域 shared の使用は許可されていません（機能ID: C）", e.getMessage());
                assertThrows(SpaceAccessDeniedException.class,
                        () -> manager.copy(manager.space("A").path("local"), manager.space("B").path("other")));
            });
        }
    }

    @Test
    void copiesAndMovesDirectoriesWithoutExposingInternalEntries() throws Exception {
        try (FileSpaceManager manager = fileSpaces.openManager()) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                Space a = manager.currentSpace();
                manager.write(a.path("tree/sub/file"), new byte[] {1, 2}, false);
                manager.copy(a.path("tree"), a.path("copy"));
                assertArrayEquals(new byte[] {1, 2}, manager.readAllBytes(a.path("copy/sub/file")));
                assertThrows(InvalidSpacePathException.class,
                        () -> manager.copy(a.path("tree"), a.path("tree/sub/nested")));
                SpaceIoException missing = assertThrows(SpaceIoException.class,
                        () -> manager.copy(a.path("missing"), a.path("missing/sub")));
                assertInstanceOf(NoSuchFileException.class, missing.getCause());
                assertInstanceOf(FileAlreadyExistsException.class,
                        assertThrows(SpaceIoException.class,
                                () -> manager.copy(a.path("tree"), a.path("copy"))).getCause());
                manager.move(a.path("copy"), a.path("moved"));
                assertArrayEquals(new byte[] {1, 2}, manager.readAllBytes(a.path("moved/sub/file")));
            });
            Files.writeString(aRoot.resolve("tree/.FILESPACE-TMP-hidden"), "hidden");
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                Space a = manager.currentSpace();
                assertEquals(List.of("sub"),
                        manager.listFiles(a.path("tree")).stream().map(entry -> entry.path().fileName()).toList());
                assertThrows(SpaceAccessDeniedException.class, () -> manager.copy(a.path("tree"), a.path("rejected")));
                assertThrows(SpaceAccessDeniedException.class, () -> manager.move(a.path("tree"), a.path("rejected")));
                assertFalse(Files.exists(aRoot.resolve("rejected")));
            });
        }
        try (var entries = Files.list(aRoot)) {
            assertFalse(entries.anyMatch(path -> path.getFileName().toString().startsWith(".filespace-tmp-")));
        }
    }

    @Test
    void rejectsDeepSymlinksWhileCleaningOnlyStagedCopies() throws Exception {
        Path deep = Files.createDirectories(aRoot.resolve("tree/a/b"));
        Path outside = Files.writeString(base.resolve("secret"), "secret");
        Files.createSymbolicLink(deep.resolve("link"), outside);
        Files.writeString(aRoot.resolve("unrelated"), "keep");
        try (FileSpaceManager manager = fileSpaces.openManager()) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                Space a = manager.currentSpace();
                assertThrows(SpaceAccessDeniedException.class, () -> manager.copy(a.path("tree"), a.path("copied")));
                assertThrows(SpaceAccessDeniedException.class, () -> manager.move(a.path("tree"), a.path("moved")));
                assertFalse(Files.exists(aRoot.resolve("copied")));
                assertFalse(Files.exists(aRoot.resolve("moved")));
                assertTrue(Files.exists(aRoot.resolve("tree/a/b/link"), LinkOption.NOFOLLOW_LINKS));
                manager.delete(a.path("tree"));
            });
        }
        assertEquals("secret", Files.readString(outside));
        assertEquals("keep", Files.readString(aRoot.resolve("unrelated")));
        try (var entries = Files.list(aRoot)) {
            assertFalse(entries.anyMatch(path -> path.getFileName().toString().startsWith(".filespace-tmp-")));
        }
    }

    @Test
    void listErrorsWritesAndTempLifecycleMatchContract() throws Exception {
        List<Path> tempPaths = new ArrayList<>();
        FileSpaceManager manager = fileSpaces.openManager();
        TempSpace first = manager.createTempSpace();
        TempSpace second = manager.createTempSpace();
        tempPaths.add(base.resolve("temp").resolve(first.id()));
        tempPaths.add(base.resolve("temp").resolve(second.id()));
        manager.write(first.path("empty"), new byte[0], false);
        manager.copy(first.path("empty"), second.path("copied"));
        ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
            Space a = manager.currentSpace();
            manager.write(a.path("d/b"), new byte[] {1, 2}, false);
            manager.write(a.path("d/a"), new byte[0], false);
            assertEquals(List.of("a", "b"),
                    manager.listFiles(a.path("d")).stream().map(entry -> entry.path().fileName()).toList());
            assertInstanceOf(NoSuchFileException.class,
                    assertThrows(SpaceIoException.class, () -> manager.listFiles(a.path("missing"))).getCause());
            assertInstanceOf(NotDirectoryException.class,
                    assertThrows(SpaceIoException.class, () -> manager.listFiles(a.path("d/a"))).getCause());
            assertInstanceOf(FileAlreadyExistsException.class,
                    assertThrows(SpaceIoException.class, () -> manager.write(a.path("d/b"), new byte[0], false))
                            .getCause());
            assertArrayEquals(new byte[] {1, 2}, manager.readAllBytes(a.path("d/b")));
            assertThrows(SpaceAccessDeniedException.class, () -> manager.newInputStream(a.path("d")));
            assertThrows(SpaceAccessDeniedException.class, () -> manager.newOutputStream(a.path("d"), true));
            assertThrows(NullPointerException.class, () -> manager.write(manager.space("B").path("x"), null, false));
        });
        manager.close();
        manager.close();
        for (Path tempPath : tempPaths) {
            assertFalse(Files.exists(tempPath));
        }
        assertThrows(SpaceAccessDeniedException.class, manager::createTempSpace);
        assertThrows(SpaceAccessDeniedException.class, () -> manager.readAllBytes(first.path("empty")));
    }

    @Test
    void rejectsOversizedFilesBeforeReading() throws Exception {
        Path huge = aRoot.resolve("huge");
        try (var channel = Files.newByteChannel(huge, Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE))) {
            channel.position((long) Integer.MAX_VALUE - 8);
            channel.write(java.nio.ByteBuffer.wrap(new byte[] {0}));
        }
        try (FileSpaceManager manager = fileSpaces.openManager()) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() ->
                    assertThrows(SpaceIoException.class, () -> manager.readAllBytes(manager.currentSpace().path("huge"))));
        }
    }

    @Test
    void fifoIsRejectedWithoutBlocking() throws Exception {
        assumeTrue(Files.isExecutable(Path.of("/usr/bin/mkfifo")));
        Process mkfifo = new ProcessBuilder("/usr/bin/mkfifo", aRoot.resolve("fifo").toString()).start();
        assertEquals(0, mkfifo.waitFor());
        Files.createSymbolicLink(aRoot.resolve("fifo-link"), Path.of("fifo"));
        assertTimeoutPreemptively(Duration.ofSeconds(3), () -> {
            try (FileSpaceManager manager = fileSpaces.openManager()) {
                ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                    for (String name : List.of("fifo", "fifo-link")) {
                        assertThrows(SpaceAccessDeniedException.class,
                                () -> manager.newInputStream(manager.currentSpace().path(name)));
                        assertThrows(SpaceAccessDeniedException.class,
                                () -> manager.newOutputStream(manager.currentSpace().path(name), true));
                    }
                });
            }
        });
    }

    @Test
    void crossFilesystemMoveCopiesBeforeRemovingSource() throws Exception {
        Path sharedMemory = Path.of("/dev/shm");
        assumeTrue(Files.isDirectory(sharedMemory) && Files.isWritable(sharedMemory));
        assumeTrue(!Files.getFileStore(base).equals(Files.getFileStore(sharedMemory)));
        Path external = Files.createTempDirectory(sharedMemory, "filespace-test-");
        Path targetRoot = external.resolve("B");
        try {
            var config = new FileSpacesConfig(
                    List.of(new BaseDirectory("app", base), new BaseDirectory("external", external)),
                    List.of(SpaceDefinition.function("A", "app", "A"),
                            SpaceDefinition.function("B", "external", "B")),
                    List.of(TransferRule.of("A", "B", TransferAction.MOVE)));
            FileSpaces cross = FileSpaces.initialize(config);
            try (FileSpaceManager manager = cross.openManager()) {
                ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                    Space a = manager.currentSpace();
                    Space b = manager.space("B");
                    manager.write(a.path("cross-dir/file"), new byte[] {3, 4}, false);
                    manager.move(a.path("cross-dir"), b.path("moved"));
                    assertFalse(Files.exists(aRoot.resolve("cross-dir")));
                    assertThrows(SpaceAccessDeniedException.class, () -> manager.readAllBytes(b.path("moved/file")));
                });
            }
            assertArrayEquals(new byte[] {3, 4}, Files.readAllBytes(targetRoot.resolve("moved/file")));
            try (var entries = Files.list(targetRoot)) {
                assertFalse(entries.anyMatch(path -> path.getFileName().toString().startsWith(".filespace-tmp-")));
            }
        } finally {
            Files.deleteIfExists(targetRoot.resolve("moved/file"));
            Files.deleteIfExists(targetRoot.resolve("moved"));
            Files.deleteIfExists(targetRoot);
            Files.deleteIfExists(external);
        }
    }

    @Test
    void virtualThreadsKeepFunctionBindingsAndTemporarySpacesIsolated() throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> work = new ArrayList<>();
            for (int i = 0; i < 30; i++) {
                int number = i;
                String id = i % 2 == 0 ? "A" : "B";
                work.add(executor.submit(() -> ScopedValue.where(ExecutionContext.FUNCTION_ID, id).run(() -> {
                    try (FileSpaceManager manager = fileSpaces.openManager()) {
                        assertEquals(id, manager.currentSpace().id());
                        TempSpace temp = manager.createTempSpace();
                        manager.write(temp.path("data"), new byte[] {(byte) number}, false);
                        manager.move(temp.path("data"), manager.currentSpace().path("worker-" + number));
                    }
                })));
            }
            for (Future<?> future : work) {
                future.get();
            }
        }
        try (var entries = Files.list(base.resolve("temp"))) {
            assertEquals(0, entries.count());
        }
        for (int i = 0; i < 30; i++) {
            Path file = base.resolve(i % 2 == 0 ? "A" : "B").resolve("worker-" + i);
            assertArrayEquals(new byte[] {(byte) i}, Files.readAllBytes(file));
        }
    }
}
