package cherry.filespace;

import java.util.Objects;

public record SharedSpace(String sharedSpaceId) implements Space {
    public SharedSpace {
        Objects.requireNonNull(sharedSpaceId, "sharedSpaceId");
        if (sharedSpaceId.isEmpty()) {
            throw new IllegalArgumentException("sharedSpaceId is empty");
        }
    }

    @Override
    public String id() {
        return sharedSpaceId;
    }
}
