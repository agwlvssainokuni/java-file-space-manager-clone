package cherry.filespace;

import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

public interface FileSpaceManager extends AutoCloseable {
    TempSpace createTempSpace();
    FunctionSpace currentSpace();
    FunctionSpace space(String functionId);
    SharedSpace sharedSpace(String id);
    List<SpaceEntry> listFiles(SpacePath directory);
    InputStream newInputStream(SpacePath file);
    byte[] readAllBytes(SpacePath file);
    OutputStream newOutputStream(SpacePath file, boolean overwrite);
    void write(SpacePath file, byte[] data, boolean overwrite);
    void createDirectories(SpacePath directory);
    void delete(SpacePath target);
    void copy(SpacePath source, SpacePath target);
    void move(SpacePath source, SpacePath target);
    @Override void close();
}
