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

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

public final class SpacePathSupport {
    static final String TEMP_PREFIX = ".filespace-tmp-";

    private SpacePathSupport() {}

    public static SpacePath create(Space space, String relativePath) {
        Objects.requireNonNull(space, "space");
        validate(relativePath);
        return new DefaultSpacePath(space, relativePath);
    }

    public static void validate(String relativePath) {
        if (relativePath == null || relativePath.indexOf('\\') >= 0
                || relativePath.indexOf('\0') >= 0 || relativePath.startsWith("/")) {
            throw new InvalidSpacePathException("Invalid relative path: " + relativePath);
        }
        if (relativePath.isEmpty()) {
            return;
        }
        for (String part : relativePath.split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || isReserved(part)) {
                throw new InvalidSpacePathException("Invalid relative path: " + relativePath);
            }
        }
    }

    static boolean isReserved(String name) {
        return name.toLowerCase(Locale.ROOT).startsWith(TEMP_PREFIX);
    }

    record DefaultSpacePath(Space space, String relativePath) implements SpacePath {
        @Override
        public String fileName() {
            return relativePath.substring(relativePath.lastIndexOf('/') + 1);
        }

        @Override
        public Optional<SpacePath> parent() {
            if (relativePath.isEmpty()) {
                return Optional.empty();
            }
            int slash = relativePath.lastIndexOf('/');
            return Optional.of(SpacePath.of(space, slash < 0 ? "" : relativePath.substring(0, slash)));
        }

        @Override
        public SpacePath resolve(String childRelativePath) {
            validate(childRelativePath);
            if (childRelativePath.isEmpty()) {
                return this;
            }
            return SpacePath.of(space, relativePath.isEmpty()
                    ? childRelativePath : relativePath + "/" + childRelativePath);
        }

        @Override
        public String toString() {
            return space.id() + ":/" + relativePath;
        }
    }
}
