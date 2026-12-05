package cherry.filespace;

public sealed interface Space permits TempSpace, FunctionSpace, SharedSpace {
    String id();

    default SpacePath rootPath() {
        return SpacePath.root(this);
    }

    default SpacePath path(String relativePath) {
        return SpacePath.of(this, relativePath);
    }
}
