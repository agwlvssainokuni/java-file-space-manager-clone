package cherry.filespace;

import java.util.Objects;

public record TempSpace(String id) implements Space {
    public TempSpace {
        Objects.requireNonNull(id, "id");
        if (id.isEmpty()) {
            throw new IllegalArgumentException("id is empty");
        }
    }
}
