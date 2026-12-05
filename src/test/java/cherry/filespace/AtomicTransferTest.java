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
import cherry.filespace.config.SpaceDefinition;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AtomicTransferTest {
    @TempDir Path base;
    FileSpaces fileSpaces;
    Path root;

    @BeforeEach
    void initialize() {
        fileSpaces = FileSpaces.initialize(new FileSpacesConfig(
                List.of(new BaseDirectory("app", base)),
                List.of(SpaceDefinition.function("A", "app", "A"),
                        SpaceDefinition.temp("app", "temp")), List.of()));
        root = base.resolve("A");
    }

    private static class RealOperations implements DefaultFileSpaceManager.FileOperations {
        @Override public void atomicMove(Path source, Path target) throws IOException {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        }

        @Override public void createLink(Path link, Path existing) throws IOException {
            Files.createLink(link, existing);
        }

        @Override public void delete(Path path) throws IOException {
            Files.delete(path);
        }
    }

    @Test
    void copyPublishesOnlyAfterStagedContentIsComplete() {
        var operations = new RealOperations() {
            @Override public void createLink(Path link, Path existing) throws IOException {
                assertFalse(Files.exists(link));
                assertTrue(existing.getFileName().toString().startsWith(".filespace-tmp-"));
                assertArrayEquals(new byte[] {1, 2, 3}, Files.readAllBytes(existing));
                super.createLink(link, existing);
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, operations)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                Space space = manager.currentSpace();
                manager.write(space.path("source"), new byte[] {1, 2, 3}, true);
                manager.copy(space.path("source"), space.path("copy"));
                assertArrayEquals(new byte[] {1, 2, 3}, manager.readAllBytes(space.path("copy")));
            });
        }
    }

    @Test
    void failedAtomicOverwritePreservesExistingFileAndCleansStaging() throws Exception {
        Files.write(root.resolve("target"), new byte[] {1});
        var operations = new RealOperations() {
            @Override public void atomicMove(Path source, Path target) throws IOException {
                throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "test");
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, operations)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                SpaceIoException e = assertThrows(SpaceIoException.class,
                        () -> manager.write(manager.currentSpace().path("target"), new byte[] {2}, true));
                assertInstanceOf(AtomicMoveNotSupportedException.class, e.getCause());
            });
        }
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(root.resolve("target")));
        assertNoStaging();
    }

    @Test
    void closeTriesEveryTemporarySpaceAndReportsAllFailures() throws Exception {
        Path tempRoot = base.resolve("temp");
        Set<Path> failingRoots = new HashSet<>();
        var failing = new DefaultFileSpaceManager(fileSpaces, new RealOperations() {
            @Override public void delete(Path path) throws IOException {
                if (failingRoots.contains(path)) {
                    throw new IOException("injected temp deletion failure");
                }
                super.delete(path);
            }
        });
        TempSpace trackedFirst = failing.createTempSpace();
        TempSpace trackedSecond = failing.createTempSpace();
        TempSpace trackedThird = failing.createTempSpace();
        failingRoots.add(tempRoot.resolve(trackedFirst.id()));
        failingRoots.add(tempRoot.resolve(trackedSecond.id()));
        Path finalFirst = tempRoot.resolve(trackedFirst.id());
        Path finalThird = tempRoot.resolve(trackedThird.id());
        var error = assertThrows(SpaceIoException.class, failing::close);
        assertEquals(1, error.getSuppressed().length);
        assertTrue(Files.exists(finalFirst));
        assertTrue(Files.exists(tempRoot.resolve(trackedSecond.id())));
        assertFalse(Files.exists(finalThird));
        failing.close();
        assertThrows(SpaceAccessDeniedException.class, failing::createTempSpace);
    }

    @Test
    void reportsCleanupFailureAsSuppressedOnWriteFailure() throws Exception {
        var operations = new RealOperations() {
            @Override public void atomicMove(Path source, Path target) throws IOException {
                throw new IOException("injected move failure");
            }

            @Override public void delete(Path path) throws IOException {
                if (path.getFileName().toString().startsWith(".filespace-tmp-")) {
                    throw new IOException("injected cleanup failure");
                }
                super.delete(path);
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, operations)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                SpaceIoException error = assertThrows(SpaceIoException.class,
                        () -> manager.write(manager.currentSpace().path("target"), new byte[] {1}, true));
                assertEquals(1, error.getSuppressed().length);
                assertEquals("injected cleanup failure", error.getSuppressed()[0].getMessage());
            });
        }
    }

    @Test
    void unsupportedHardLinksFallBackButExistingDestinationDoesNot() throws Exception {
        Files.write(root.resolve("source"), new byte[] {5});
        var fallback = new RealOperations() {
            @Override public void createLink(Path link, Path existing) throws IOException {
                throw new FileSystemException(link.toString(), existing.toString(), "hard links unsupported");
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, fallback)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() ->
                    manager.copy(manager.currentSpace().path("source"), manager.currentSpace().path("fallback")));
        }
        assertArrayEquals(new byte[] {5}, Files.readAllBytes(root.resolve("fallback")));
        var exists = new RealOperations() {
            @Override public void createLink(Path link, Path existing) throws IOException {
                throw new FileAlreadyExistsException(link.toString());
            }

            @Override public void atomicMove(Path source, Path target) {
                throw new AssertionError("must not fall back after FileAlreadyExistsException");
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, exists)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                SpaceIoException e = assertThrows(SpaceIoException.class,
                        () -> manager.copy(manager.currentSpace().path("source"), manager.currentSpace().path("dest")));
                assertInstanceOf(FileAlreadyExistsException.class, e.getCause());
            });
        }
        assertFalse(Files.exists(root.resolve("dest")));
        assertNoStaging();
    }

    @Test
    void onlyUnsupportedAtomicMoveFallsBackToCopy() throws Exception {
        Files.write(root.resolve("source"), new byte[] {7});
        var fallback = new RealOperations() {
            @Override public void atomicMove(Path source, Path target) throws IOException {
                throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "test");
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, fallback)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() ->
                    manager.move(manager.currentSpace().path("source"), manager.currentSpace().path("moved")));
        }
        assertFalse(Files.exists(root.resolve("source")));
        assertArrayEquals(new byte[] {7}, Files.readAllBytes(root.resolve("moved")));
        Files.write(root.resolve("source2"), new byte[] {8});
        var failure = new RealOperations() {
            @Override public void atomicMove(Path source, Path target) throws IOException {
                throw new IOException("injected failure");
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, failure)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() ->
                    assertThrows(SpaceIoException.class,
                            () -> manager.move(manager.currentSpace().path("source2"), manager.currentSpace().path("fail"))));
        }
        assertArrayEquals(new byte[] {8}, Files.readAllBytes(root.resolve("source2")));
        assertFalse(Files.exists(root.resolve("fail")));
        assertNoStaging();
    }

    @Test
    void failedCrossFilesystemCopyLeavesSourceAndNoDestination() throws Exception {
        Files.write(root.resolve("source"), new byte[] {7});
        var operations = new RealOperations() {
            @Override public void atomicMove(Path source, Path target) throws IOException {
                throw new AtomicMoveNotSupportedException(source.toString(), target.toString(), "test");
            }

            @Override public void createLink(Path link, Path existing) throws IOException {
                throw new IOException("injected copy failure");
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, operations)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                SpaceIoException error = assertThrows(SpaceIoException.class,
                        () -> manager.move(manager.currentSpace().path("source"), manager.currentSpace().path("dest")));
                assertTrue(error.getMessage().contains("宛先には何も作っていません"));
            });
        }
        assertArrayEquals(new byte[] {7}, Files.readAllBytes(root.resolve("source")));
        assertFalse(Files.exists(root.resolve("dest")));
        assertNoStaging();
    }

    @Test
    void competingDestinationSurvivesFailedNoOverwritePublish() throws Exception {
        Files.write(root.resolve("source"), new byte[] {1});
        var operations = new RealOperations() {
            @Override public void createLink(Path link, Path existing) throws IOException {
                Files.write(link, new byte[] {9});
                super.createLink(link, existing);
            }
        };
        try (FileSpaceManager manager = new DefaultFileSpaceManager(fileSpaces, operations)) {
            ScopedValue.where(ExecutionContext.FUNCTION_ID, "A").run(() -> {
                SpaceIoException e = assertThrows(SpaceIoException.class,
                        () -> manager.copy(manager.currentSpace().path("source"), manager.currentSpace().path("dest")));
                assertInstanceOf(FileAlreadyExistsException.class, e.getCause());
            });
        }
        assertArrayEquals(new byte[] {9}, Files.readAllBytes(root.resolve("dest")));
        assertArrayEquals(new byte[] {1}, Files.readAllBytes(root.resolve("source")));
        assertNoStaging();
    }

    private void assertNoStaging() throws IOException {
        try (var entries = Files.list(root)) {
            assertEquals(0, entries.filter(path -> path.getFileName().toString().startsWith(".filespace-tmp-")).count());
        }
    }
}
