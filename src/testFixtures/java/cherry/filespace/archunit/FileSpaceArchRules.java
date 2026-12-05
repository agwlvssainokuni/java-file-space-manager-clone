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
package cherry.filespace.archunit;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import com.tngtech.archunit.base.DescribedPredicate;
import java.util.Set;

public final class FileSpaceArchRules {
    private static final String DESCRIPTION =
            "基盤（cherry.filespace）の外のクラスはファイル API を直接使ってはならない";
    private static final String REASON =
            "ファイルの操作を基盤の領域に限り、パスのトラバーサル対策を迂回させないため";
    private static final Set<String> FORBIDDEN_TYPES = Set.of(
            "java.nio.file.Files",
            "java.nio.file.FileSystems",
            "java.nio.file.spi.FileSystemProvider",
            "java.io.File",
            "java.io.FileInputStream",
            "java.io.FileOutputStream",
            "java.io.FileReader",
            "java.io.FileWriter",
            "java.io.RandomAccessFile",
            "java.nio.channels.FileChannel",
            "java.nio.channels.AsynchronousFileChannel");

    public static final ArchRule NO_DIRECT_FILE_ACCESS = ArchRuleDefinition.classes()
            .that(new DescribedPredicate<>("are outside the filespace API packages") {
                @Override
                public boolean test(JavaClass type) {
                    String packageName = type.getPackageName();
                    return !packageName.equals("cherry.filespace")
                            && !packageName.equals("cherry.filespace.config");
                }
            })
            .should(new ArchCondition<>("not directly use file APIs") {
                @Override
                public void check(JavaClass type, ConditionEvents events) {
                    type.getDirectDependenciesFromSelf().stream()
                            .filter(dependency -> FORBIDDEN_TYPES.contains(dependency.getTargetClass().getName()))
                            .forEach(dependency -> events.add(SimpleConditionEvent.violated(
                                    type, DESCRIPTION + ": " + type.getName() + " -> "
                                            + dependency.getTargetClass().getName())));
                    type.getMethodCallsFromSelf().stream()
                            .filter(FileSpaceArchRules::isPathEscape)
                            .forEach(call -> events.add(SimpleConditionEvent.violated(
                                    type, DESCRIPTION + ": " + type.getName() + " -> " + call.getDescription())));
                }
            })
            .because(REASON)
            .as(DESCRIPTION)
            .allowEmptyShould(true);

    private static boolean isPathEscape(JavaMethodCall call) {
        return call.getTarget().getOwner().getName().equals("java.nio.file.Path")
                && Set.of("toFile", "toRealPath").contains(call.getName());
    }

    private FileSpaceArchRules() {}
}
