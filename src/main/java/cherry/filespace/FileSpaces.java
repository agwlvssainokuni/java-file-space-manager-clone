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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public final class FileSpaces {
    private final FileSpacesConfig config;
    private final TransferPolicy policy;
    private final Map<String, Path> roots;
    private final Map<String, SharedSpaceDefinition> shared;

    private FileSpaces(FileSpacesConfig config, Map<String, Path> roots,
            Map<String, SharedSpaceDefinition> shared) {
        this.config = config;
        this.policy = TransferPolicy.from(config);
        this.roots = Map.copyOf(roots);
        this.shared = Map.copyOf(shared);
    }

    public static FileSpaces initialize(FileSpacesConfig config) {
        Objects.requireNonNull(config, "config");
        Map<String, Path> bases = new HashMap<>();
        Map<String, Path> roots = new HashMap<>();
        Map<String, SharedSpaceDefinition> shared = new HashMap<>();
        for (BaseDirectory base : config.baseDirectories()) {
            if (!Files.isDirectory(base.path())) {
                throw new IllegalArgumentException("Invalid base directory: " + base.name());
            }
            try {
                bases.put(base.name(), base.path().toRealPath());
            } catch (IOException e) {
                throw new SpaceIoException("Cannot resolve base directory: " + base.name(), e);
            }
        }
        for (SpaceDefinition space : config.spaces()) {
            initializeRoot(roots, bases, space.id(), space.baseDirectory(), space.subPath());
        }
        for (SharedSpaceDefinition space : config.sharedSpaces()) {
            initializeRoot(roots, bases, space.id(), space.baseDirectory(), space.subPath());
            shared.put(space.id(), space);
        }
        return new FileSpaces(config, roots, shared);
    }

    private static void initializeRoot(Map<String, Path> roots, Map<String, Path> bases,
            String id, String baseName, String subPath) {
        Path base = Objects.requireNonNull(bases.get(baseName));
        try {
            Path root = Files.createDirectories(base.resolve(subPath)).toRealPath();
            if (!root.startsWith(base)) {
                throw new IllegalArgumentException("Space outside base directory: " + id);
            }
            for (Path other : roots.values()) {
                if (root.startsWith(other) || other.startsWith(root)) {
                    throw new IllegalArgumentException("Overlapping space roots: " + id);
                }
            }
            roots.put(id, root);
        } catch (IOException e) {
            throw new SpaceIoException("Cannot initialize space: " + id, e);
        }
    }

    public FileSpaceManager openManager() {
        return new DefaultFileSpaceManager(this);
    }

    public FileSpacesConfig config() {
        return config;
    }

    public TransferPolicy policy() {
        return policy;
    }

    Map<String, Path> roots() {
        return roots;
    }

    Map<String, SharedSpaceDefinition> shared() {
        return shared;
    }
}
