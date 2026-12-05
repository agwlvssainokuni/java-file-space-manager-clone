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
