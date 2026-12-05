package cherry.filespace;

import java.util.Objects;

public record FunctionSpace(String functionId) implements Space {
    public FunctionSpace {
        Objects.requireNonNull(functionId, "functionId");
        if (functionId.isEmpty()) {
            throw new IllegalArgumentException("functionId is empty");
        }
    }

    @Override
    public String id() {
        return functionId;
    }
}
