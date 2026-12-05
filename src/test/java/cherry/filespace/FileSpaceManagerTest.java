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
import cherry.filespace.config.TransferAction;
import cherry.filespace.config.TransferRule;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FileSpaceManagerTest {
    @TempDir
    Path temporaryDirectory;

    private FileSpaces initialize() throws Exception {
        Path app = Files.createDirectory(temporaryDirectory.resolve("app"));
        FileSpacesConfig config = new FileSpacesConfig(
                List.of(new BaseDirectory("app", app)),
                List.of(
                        SpaceDefinition.temp("app", "temp"),
                        SpaceDefinition.function("INGEST", "app", "functions/INGEST"),
                        SpaceDefinition.function("EXPORT", "app", "functions/EXPORT")),
                List.of(TransferRule.of("INGEST", "EXPORT", TransferAction.COPY)));
        return FileSpaces.initialize(config);
    }

    @Test
    void rejectsUnsafeRelativePathsAndPreservesDotNames() {
        assertThrows(InvalidSpacePathException.class, () -> SpacePath.of(new FunctionSpace("X"), "../secret"));
        assertThrows(InvalidSpacePathException.class, () -> SpacePath.of(new FunctionSpace("X"), "a//b"));
        assertThrows(InvalidSpacePathException.class,
                () -> SpacePath.of(new FunctionSpace("X"), ".FILESPACE-TMP-hidden"));
        SpacePath path = SpacePath.of(new FunctionSpace("X"), ".hidden.txt");
        assertEquals(".hidden", path.baseName());
        assertEquals("txt", path.extension());
    }

    @Test
    void pathPartsAndParentRemainWithinTheirSpace() {
        Space space = new FunctionSpace("INGEST");
        SpacePath file = space.path("nested/report.csv");
        assertEquals("report.csv", file.fileName());
        assertEquals("nested", file.parent().orElseThrow().relativePath());
        assertEquals("report", file.baseName());
        assertEquals("csv", file.extension());
        assertEquals(space.rootPath(), space.path("nested").parent().orElseThrow());
    }

    @Test
    void writesCopiesAndCleansUpTemporarySpace() throws Exception {
        FileSpaces fileSpaces = initialize();
        ScopedValue.where(ExecutionContext.FUNCTION_ID, "INGEST").run(() -> {
            Path tempPath;
            try (FileSpaceManager manager = fileSpaces.openManager()) {
                TempSpace temp = manager.createTempSpace();
                tempPath = fileSpaces.config().baseDirectories().getFirst().path()
                        .resolve("temp").resolve(temp.id());
                SpacePath source = temp.path("data.txt");
                manager.write(source, "payload".getBytes(java.nio.charset.StandardCharsets.UTF_8), false);
                manager.copy(source, manager.currentSpace().path("copy.txt"));
                assertArrayEquals("payload".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        manager.readAllBytes(manager.currentSpace().path("copy.txt")));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            assertFalse(Files.exists(tempPath));
        });
    }

    @Test
    void transferRulesAreDirectionalAndActionSpecific() throws Exception {
        FileSpaces fileSpaces = initialize();
        ScopedValue.where(ExecutionContext.FUNCTION_ID, "INGEST").run(() -> {
            try (FileSpaceManager manager = fileSpaces.openManager()) {
                manager.write(manager.currentSpace().path("input"), new byte[] {1}, false);
                manager.copy(manager.currentSpace().path("input"), manager.space("EXPORT").path("input"));
                assertThrows(SpaceAccessDeniedException.class,
                        () -> manager.move(manager.currentSpace().path("input"), manager.space("EXPORT").path("moved")));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        ScopedValue.where(ExecutionContext.FUNCTION_ID, "EXPORT").run(() -> {
            try (FileSpaceManager manager = fileSpaces.openManager()) {
                assertEquals(1, manager.listFiles(manager.space("INGEST").rootPath()).size());
            }
        });
    }

    @Test
    void rejectsSymlinkEscape() throws Exception {
        FileSpaces fileSpaces = initialize();
        Path outside = Files.writeString(temporaryDirectory.resolve("outside.txt"), "outside");
        Path root = fileSpaces.config().baseDirectories().getFirst().path().resolve("functions/INGEST");
        Files.createSymbolicLink(root.resolve("escape"), outside);
        ScopedValue.where(ExecutionContext.FUNCTION_ID, "INGEST").run(() -> {
            try (FileSpaceManager manager = fileSpaces.openManager()) {
                assertThrows(SpaceAccessDeniedException.class,
                        () -> manager.readAllBytes(manager.currentSpace().path("escape")));
            }
        });
    }
}
