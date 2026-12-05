package cherry.filespace;

public class SpaceException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public SpaceException(String message) {
        super(message);
    }

    public SpaceException(String message, Throwable cause) {
        super(message, cause);
    }
}
