package cherry.filespace;

import java.util.Objects;

public record SpaceEntry(SpacePath path, EntryType type, long size) {
    public SpaceEntry {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(type, "type");
        if (size < 0) {
            throw new IllegalArgumentException("size is negative");
        }
    }

    public enum EntryType {
        FILE,
        DIRECTORY
    }
}
