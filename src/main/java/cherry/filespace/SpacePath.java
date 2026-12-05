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
