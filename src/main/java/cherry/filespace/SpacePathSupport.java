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
