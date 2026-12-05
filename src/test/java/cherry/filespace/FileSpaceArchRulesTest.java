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

import cherry.filespace.archunit.FileSpaceArchRules;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import example.ArchitectureCases;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FileSpaceArchRulesTest {
    @Test
    void detectsDirectFileApiUsageOutsideTheCorePackages() {
        var classes = new ClassFileImporter().importPackages("example");
        assertTrue(classes.get("example.DirectFileAccess").getDirectDependenciesFromSelf().stream()
                .anyMatch(dependency -> dependency.getTargetClass().getName().equals("java.nio.file.Files")));
        AssertionError error = assertThrows(
                AssertionError.class, () -> FileSpaceArchRules.NO_DIRECT_FILE_ACCESS.check(classes));
        assertTrue(error.getMessage().contains("example.DirectFileAccess"));
        assertTrue(error.getMessage().contains("java.nio.file.Files"));
    }

    @Test
    void distinguishesPathOperationsFromEscapeAndFileTypes() {
        ClassFileImporter importer = new ClassFileImporter();
        for (Class<?> type : new Class<?>[] {ArchitectureCases.FileParameter.class,
                ArchitectureCases.RealPath.class, ArchitectureCases.ToFile.class}) {
            AssertionError error = assertThrows(AssertionError.class,
                    () -> FileSpaceArchRules.NO_DIRECT_FILE_ACCESS.check(importer.importClasses(type)));
            assertTrue(error.getMessage().contains(type.getName()));
            assertTrue(error.getMessage().contains(type == ArchitectureCases.FileParameter.class
                    ? "java.io.File" : type == ArchitectureCases.ToFile.class ? "toFile" : "toRealPath"));
        }
        assertDoesNotThrow(() ->
                FileSpaceArchRules.NO_DIRECT_FILE_ACCESS.check(importer.importClasses(ArchitectureCases.SafePath.class)));
        assertDoesNotThrow(() ->
                FileSpaceArchRules.NO_DIRECT_FILE_ACCESS.check(importer.importClasses(FileSpaceArchRules.class)));
    }
}
