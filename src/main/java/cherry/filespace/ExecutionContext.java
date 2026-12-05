package cherry.filespace;

public final class ExecutionContext {
    public static final ScopedValue<String> FUNCTION_ID = ScopedValue.newInstance();

    private ExecutionContext() {}
}
