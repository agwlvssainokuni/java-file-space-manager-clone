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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

public record FileSpacesConfig(
        List<BaseDirectory> baseDirectories,
        List<SpaceDefinition> spaces,
        List<TransferRule> transfers,
        List<SharedSpaceDefinition> sharedSpaces) {
    public static final String APP_BASE_DIRECTORY = "app";

    public FileSpacesConfig {
        checkList(baseDirectories);
        checkList(spaces);
        checkList(transfers);
        checkList(sharedSpaces);
        baseDirectories = List.copyOf(baseDirectories);
        spaces = List.copyOf(spaces);
        transfers = List.copyOf(transfers);
        sharedSpaces = List.copyOf(sharedSpaces);

        Set<String> bases = new HashSet<>();
        for (BaseDirectory base : baseDirectories) {
            if (!bases.add(base.name())) {
                throw new IllegalArgumentException("Duplicate base directory: " + base.name());
            }
        }
        if (!bases.contains(APP_BASE_DIRECTORY)) {
            throw new IllegalArgumentException("Missing app base directory");
        }
        Set<String> ids = new HashSet<>();
        Set<String> functions = new HashSet<>();
        List<Location> locations = new ArrayList<>();
        for (SpaceDefinition space : spaces) {
            if (!ids.add(space.id())) {
                throw new IllegalArgumentException(space.ephemeral()
                        ? "一時領域は 1 つだけ" : "Duplicate space: " + space.id());
            }
            if (!space.ephemeral()) {
                functions.add(space.id());
            }
            addLocation(locations, bases, space.baseDirectory(), space.subPath());
        }
        for (SharedSpaceDefinition space : sharedSpaces) {
            if (!ids.add(space.id()) || !functions.containsAll(space.functionIds())) {
                throw new IllegalArgumentException("Invalid shared space: " + space.id());
            }
            addLocation(locations, bases, space.baseDirectory(), space.subPath());
        }
        for (TransferRule rule : transfers) {
            if (!functions.contains(rule.from()) || !functions.contains(rule.to())) {
                throw new IllegalArgumentException("Invalid transfer rule");
            }
        }
    }

    public FileSpacesConfig(List<BaseDirectory> baseDirectories, List<SpaceDefinition> spaces,
            List<TransferRule> transfers) {
        this(baseDirectories, spaces, transfers, List.of());
    }

    public Optional<SpaceDefinition> tempSpace() {
        return spaces.stream().filter(SpaceDefinition::ephemeral).findFirst();
    }

    private static void checkList(List<?> list) {
        if (list == null || list.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("Invalid configuration list");
        }
    }

    private static void addLocation(List<Location> locations, Set<String> bases, String base, String subPath) {
        if (!bases.contains(base)) {
            throw new IllegalArgumentException("Unknown base directory: " + base);
        }
        for (Location existing : locations) {
            if (existing.base().equals(base)
                    && (ancestor(existing.subPath(), subPath) || ancestor(subPath, existing.subPath()))) {
                throw new IllegalArgumentException("Overlapping space paths");
            }
        }
        locations.add(new Location(base, subPath));
    }

    private static boolean ancestor(String parent, String child) {
        return parent.isEmpty() || parent.equals(child) || child.startsWith(parent + "/");
    }

    private record Location(String base, String subPath) {}
}
