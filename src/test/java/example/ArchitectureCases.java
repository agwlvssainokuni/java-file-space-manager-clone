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
package example;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;

public final class ArchitectureCases {
    private ArchitectureCases() {}

    public static final class FileParameter {
        public void use(File file) {
            file.getName();
        }
    }

    public static final class RealPath {
        public Path use(Path path) throws IOException {
            return path.toRealPath();
        }
    }

    public static final class ToFile {
        public Object use(Path path) {
            return path.toFile();
        }
    }

    public static final class SafePath {
        public Path use(String value) {
            return Path.of(value).resolve("child");
        }
    }
}
