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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileSpacesConfigTest {
    @TempDir Path base;

    @Test
    void rejectsInvalidConfigurationsAndSnapshotsCollections() {
        var app = new BaseDirectory("app", base);
        var a = SpaceDefinition.function("A", "app", "functions/A");
        var b = SpaceDefinition.function("B", "app", "functions/AB");
        var functions = new HashSet<>(Set.of("A"));
        var shared = new SharedSpaceDefinition("shared", "app", "shared", functions);
        functions.clear();
        var definitions = new ArrayList<>(List.of(a, b));
        var config = new FileSpacesConfig(List.of(app), definitions,
                List.of(TransferRule.of("A", "B", TransferAction.COPY),
                        TransferRule.of("A", "B", TransferAction.MOVE)), List.of(shared));
        definitions.clear();
        assertEquals(2, config.spaces().size());
        assertEquals(Set.of("A"), shared.functionIds());
        assertThrows(UnsupportedOperationException.class, () -> config.spaces().clear());
        TransferPolicy policy = TransferPolicy.from(config);
        assertTrue(policy.allows("A", "B", TransferAction.COPY));
        assertTrue(policy.allows("A", "B", TransferAction.MOVE));
        assertFalse(policy.allows("B", "A", TransferAction.COPY));
        assertTrue(policy.hasAnyRule("B", "A"));
        assertFalse(policy.hasAnyRule("@temp", "A"));

        assertThrows(IllegalArgumentException.class, () -> new FileSpacesConfig(List.of(), List.of(a), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FileSpacesConfig(List.of(app, app), List.of(a), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FileSpacesConfig(List.of(app), List.of(a, a), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FileSpacesConfig(List.of(app),
                        List.of(SpaceDefinition.temp("app", "t1"), SpaceDefinition.temp("app", "t2")), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FileSpacesConfig(List.of(app), List.of(a, b),
                        List.of(TransferRule.of("@temp", "A", TransferAction.COPY))));
        assertThrows(IllegalArgumentException.class,
                () -> new FileSpacesConfig(List.of(app),
                        List.of(a, SpaceDefinition.function("C", "app", "functions/A/sub")), List.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new FileSpacesConfig(List.of(app), List.of(a), List.of(),
                        List.of(new SharedSpaceDefinition("s", "app", "x", Set.of("missing")))));
        for (String invalid : List.of("../escape", "a/../b", "/abs", "a//b", "a/", "./a", "a\\b",
                ".filespace-tmp-x")) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> SpaceDefinition.function("X", "app", invalid));
            assertTrue(e.getCause() instanceof InvalidSpacePathException);
        }
    }

    @Test
    void rejectsResolvedRootsOutsideOrOverlappingAcrossBases() throws Exception {
        Path outside = Files.createDirectory(base.resolve("outside"));
        Path app = Files.createDirectory(base.resolve("app"));
        Files.createSymbolicLink(app.resolve("escape"), outside);
        var escape = new FileSpacesConfig(List.of(new BaseDirectory("app", app)),
                List.of(SpaceDefinition.function("A", "app", "escape")), List.of());
        assertThrows(IllegalArgumentException.class, () -> FileSpaces.initialize(escape));

        Path nestedBase = Files.createDirectory(app.resolve("nested"));
        var overlap = new FileSpacesConfig(List.of(new BaseDirectory("app", app),
                new BaseDirectory("nested", nestedBase)),
                List.of(SpaceDefinition.function("A", "app", "nested"),
                        SpaceDefinition.function("B", "nested", "child")), List.of());
        assertThrows(IllegalArgumentException.class, () -> FileSpaces.initialize(overlap));
    }
}
