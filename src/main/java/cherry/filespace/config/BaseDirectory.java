package cherry.filespace.config;

import java.nio.file.Path;

public record BaseDirectory(String name, Path path) {
    public BaseDirectory {
        if (name == null || name.isEmpty() || path == null) {
            throw new IllegalArgumentException("Invalid base directory");
        }
    }
}
