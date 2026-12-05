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
package cherry.filespace.config;

import cherry.filespace.InvalidSpacePathException;
import cherry.filespace.SpacePathSupport;
import java.util.Objects;
import java.util.Set;

public record SharedSpaceDefinition(String id, String baseDirectory, String subPath, Set<String> functionIds) {
    public SharedSpaceDefinition {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(functionIds, "functionIds");
        if (id.isEmpty() || id.contains("/") || id.startsWith("@")
                || baseDirectory == null || baseDirectory.isEmpty()
                || subPath == null || functionIds.isEmpty() || functionIds.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Invalid shared space definition");
        }
        try {
            SpacePathSupport.validate(subPath);
        } catch (InvalidSpacePathException e) {
            throw new IllegalArgumentException("Invalid space subpath", e);
        }
        functionIds = Set.copyOf(functionIds);
    }
}
