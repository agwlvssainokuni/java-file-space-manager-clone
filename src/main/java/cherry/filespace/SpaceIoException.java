package cherry.filespace;

import java.io.IOException;
import java.util.Objects;

public class SpaceIoException extends SpaceException {
    private static final long serialVersionUID = 1L;

    public SpaceIoException(String message, IOException cause) {
        super(message, Objects.requireNonNull(cause, "cause"));
    }

    @Override
    public IOException getCause() {
        return (IOException) super.getCause();
    }
}
