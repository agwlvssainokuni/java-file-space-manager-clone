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
