package cherry.filespace;

public class SpaceAccessDeniedException extends SpaceException {
    private static final long serialVersionUID = 1L;

    public SpaceAccessDeniedException(String message) {
        super(message);
    }
}
