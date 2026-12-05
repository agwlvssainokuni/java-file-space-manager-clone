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

import java.util.Optional;

public sealed interface SpacePath permits SpacePathSupport.DefaultSpacePath {
    Space space();

    String relativePath();

    String fileName();

    default String extension() {
        String name = fileName();
        int dot = name.lastIndexOf('.');
        return dot <= 0 || dot == name.length() - 1 ? "" : name.substring(dot + 1);
    }

    default String baseName() {
        String name = fileName();
        return extension().isEmpty() ? name : name.substring(0, name.lastIndexOf('.'));
    }

    Optional<SpacePath> parent();

    SpacePath resolve(String childRelativePath);

    static SpacePath root(Space space) {
        return of(space, "");
    }

    static SpacePath of(Space space, String relativePath) {
        return SpacePathSupport.create(space, relativePath);
    }
}
