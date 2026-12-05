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

public record SpaceDefinition(String id, String baseDirectory, String subPath, boolean ephemeral) {
    public static final String TEMP_ID = "@temp";

    public SpaceDefinition {
        if (id == null || id.isEmpty() || baseDirectory == null || baseDirectory.isEmpty()
                || subPath == null || ephemeral != TEMP_ID.equals(id)
                || (!ephemeral && id.contains("/"))) {
            throw new IllegalArgumentException("Invalid space definition");
        }
        try {
            SpacePathSupport.validate(subPath);
        } catch (InvalidSpacePathException e) {
            throw new IllegalArgumentException("Invalid space subpath", e);
        }
    }

    public static SpaceDefinition temp(String baseDirectory, String subPath) {
        return new SpaceDefinition(TEMP_ID, baseDirectory, subPath, true);
    }

    public static SpaceDefinition function(String functionId, String baseDirectory, String subPath) {
        return new SpaceDefinition(functionId, baseDirectory, subPath, false);
    }
}
