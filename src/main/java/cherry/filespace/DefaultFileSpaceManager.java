/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package cherry.filespace;

import cherry.filespace.SpaceEntry.EntryType;
import cherry.filespace.config.SharedSpaceDefinition;
import cherry.filespace.config.SpaceDefinition;
import cherry.filespace.config.TransferAction;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

final class DefaultFileSpaceManager implements FileSpaceManager {
    private static final LinkOption NOFOLLOW = LinkOption.NOFOLLOW_LINKS;
    private static final FileOperations DEFAULT_OPERATIONS = new FileOperations() {
        @Override public void atomicMove(Path source, Path target) throws IOException {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        }

        @Override public void createLink(Path link, Path existing) throws IOException {
            Files.createLink(link, existing);
        }

        @Override public void delete(Path path) throws IOException {
            Files.delete(path);
        }
    };
    private final FileSpaces spaces;
    private final FileOperations operations;
    private final Map<String, Path> temps = new HashMap<>();
    private boolean closed;

    DefaultFileSpaceManager(FileSpaces spaces) {
        this(spaces, DEFAULT_OPERATIONS);
    }

    DefaultFileSpaceManager(FileSpaces spaces, FileOperations operations) {
        this.spaces = spaces;
        this.operations = Objects.requireNonNull(operations);
    }

    interface FileOperations {
        void atomicMove(Path source, Path target) throws IOException;
        void createLink(Path link, Path existing) throws IOException;
        void delete(Path path) throws IOException;
    }

    private void checkOpen() {
        if (closed) {
            throw new SpaceAccessDeniedException("閉じた FileSpaceManager は使えません");
        }
    }

    private @Nullable String currentId() {
        if (!ExecutionContext.FUNCTION_ID.isBound()) {
            return null;
        }
        String id = ExecutionContext.FUNCTION_ID.get();
        return isFunction(id) ? id : null;
    }

    private boolean isFunction(String id) {
        return id != null && !id.equals(SpaceDefinition.TEMP_ID)
                && spaces.roots().containsKey(id) && !spaces.shared().containsKey(id);
    }

    private boolean own(Space space) {
        if (space instanceof TempSpace) {
            return temps.containsKey(space.id());
        }
        if (space instanceof FunctionSpace) {
            return isFunction(space.id()) && space.id().equals(currentId());
        }
        SharedSpaceDefinition shared = spaces.shared().get(space.id());
        return shared != null && currentId() != null && shared.functionIds().contains(currentId());
    }

    private SpaceAccessDeniedException denied(Space space, String suffix) {
        if (space instanceof SharedSpace) {
            String message = ExecutionContext.FUNCTION_ID.isBound()
                    ? "共用領域 " + space.id() + " の使用は許可されていません（機能ID: "
                            + ExecutionContext.FUNCTION_ID.get() + "）"
                    : "機能ID が束縛されていないため、共用領域 " + space.id() + " は使えません";
            return new SpaceAccessDeniedException(message + suffix);
        }
        return new SpaceAccessDeniedException("領域の使用は許可されていません: " + space.id() + suffix);
    }

    private void validate(SpacePath path) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(path.space(), "space");
        SpacePathSupport.validate(path.relativePath());
    }

    private Path root(Space space) {
        Path root;
        if (space instanceof TempSpace) {
            root = temps.get(space.id());
        } else if (space instanceof SharedSpace) {
            root = spaces.shared().containsKey(space.id()) ? spaces.roots().get(space.id()) : null;
        } else {
            root = isFunction(space.id()) ? spaces.roots().get(space.id()) : null;
        }
        if (root == null) {
            throw denied(space, "");
        }
        return root;
    }

    private Path direct(SpacePath path) {
        checkOpen();
        validate(path);
        if (!own(path.space())) {
            throw denied(path.space(), "");
        }
        return resolve(path);
    }

    private Path resolve(SpacePath path) {
        Path root = root(path.space());
        Path candidate = root.resolve(path.relativePath());
        Path ancestor = candidate;
        while (ancestor != null && !Files.exists(ancestor, NOFOLLOW)) {
            ancestor = ancestor.getParent();
        }
        if (ancestor == null || !ancestor.startsWith(root)) {
            throw io(path, new NoSuchFileException(root.toString()));
        }
        try {
            Path real = ancestor.toRealPath();
            Path result = real.resolve(ancestor.relativize(candidate));
            if (!result.startsWith(root)) {
                throw denied(path.space(), ": " + path);
            }
            return result;
        } catch (NoSuchFileException e) {
            throw new SpaceAccessDeniedException("リンク先を解決できません: " + path);
        } catch (IOException e) {
            throw io(path, e);
        }
    }

    private Path resolveEntry(SpacePath path) {
        if (path.relativePath().isEmpty()) {
            return root(path.space());
        }
        return resolve(path.parent().orElseThrow()).resolve(path.fileName());
    }

    private static SpaceIoException io(SpacePath path, IOException cause) {
        SpaceIoException error = new SpaceIoException("ファイル操作に失敗しました: " + path, cause);
        for (Throwable suppressed : cause.getSuppressed()) {
            error.addSuppressed(suppressed);
        }
        return error;
    }

    @Override
    public TempSpace createTempSpace() {
        checkOpen();
        Path base = spaces.roots().get(SpaceDefinition.TEMP_ID);
        if (base == null) {
            throw new SpaceAccessDeniedException("一時領域が設定されていません");
        }
        String id = UUID.randomUUID().toString();
        try {
            Path path = Files.createDirectory(base.resolve(id));
            temps.put(id, path);
            return new TempSpace(id);
        } catch (IOException e) {
            throw new SpaceIoException("一時領域を作成できません", e);
        }
    }

    @Override
    public FunctionSpace currentSpace() {
        checkOpen();
        String id = currentId();
        if (id == null) {
            throw new SpaceAccessDeniedException("有効な機能ID がありません");
        }
        return new FunctionSpace(id);
    }

    @Override
    public FunctionSpace space(String functionId) {
        checkOpen();
        if (!isFunction(functionId)) {
            throw new SpaceAccessDeniedException("設定にない機能ID です: " + functionId);
        }
        return new FunctionSpace(functionId);
    }

    @Override
    public SharedSpace sharedSpace(String id) {
        checkOpen();
        if (id == null || !spaces.shared().containsKey(id)) {
            throw new SpaceAccessDeniedException("設定にない共用領域です: " + id);
        }
        return new SharedSpace(id);
    }

    @Override
    public List<SpaceEntry> listFiles(SpacePath directory) {
        checkOpen();
        validate(directory);
        Space space = directory.space();
        if (!own(space) && !(space instanceof FunctionSpace && isFunction(space.id())
                && currentId() != null && spaces.policy().hasAnyRule(currentId(), space.id()))) {
            throw denied(space, "");
        }
        Path path = resolve(directory);
        try {
            if (!Files.exists(path, NOFOLLOW)) {
                throw new NoSuchFileException(path.toString());
            }
            if (!Files.isDirectory(path, NOFOLLOW)) {
                throw new NotDirectoryException(path.toString());
            }
            List<SpaceEntry> entries = new ArrayList<>();
            try (Stream<Path> children = Files.list(path)) {
                for (Path child : children.toList()) {
                    String name = child.getFileName().toString();
                    try {
                        SpacePathSupport.validate(name);
                    } catch (InvalidSpacePathException e) {
                        continue;
                    }
                    BasicFileAttributes attr = Files.readAttributes(child, BasicFileAttributes.class, NOFOLLOW);
                    if (attr.isRegularFile()) {
                        entries.add(new SpaceEntry(directory.resolve(name), EntryType.FILE, attr.size()));
                    } else if (attr.isDirectory()) {
                        entries.add(new SpaceEntry(directory.resolve(name), EntryType.DIRECTORY, 0));
                    }
                }
            }
            entries.sort(Comparator.comparing(e -> e.path().fileName()));
            return List.copyOf(entries);
        } catch (UncheckedIOException e) {
            throw io(directory, Objects.requireNonNull(e.getCause()));
        } catch (IOException e) {
            throw io(directory, e);
        }
    }

    private static void regular(Path path, SpacePath logical, boolean mustExist) throws IOException {
        if (!Files.exists(path, NOFOLLOW) && !mustExist) {
            return;
        }
        BasicFileAttributes attr = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW);
        if (!attr.isRegularFile()) {
            throw new SpaceAccessDeniedException("通常のファイルではありません: " + logical);
        }
    }

    @Override
    public InputStream newInputStream(SpacePath file) {
        Path path = direct(file);
        try {
            regular(path, file, true);
            return Files.newInputStream(path, StandardOpenOption.READ, NOFOLLOW);
        } catch (IOException e) {
            throw io(file, e);
        }
    }

    @Override
    public byte[] readAllBytes(SpacePath file) {
        Path path = direct(file);
        try {
            regular(path, file, true);
            int limit = Integer.MAX_VALUE - 8;
            if (Files.size(path) > limit) {
                throw new IOException("File exceeds read limit");
            }
            try (InputStream input = Files.newInputStream(path, StandardOpenOption.READ, NOFOLLOW)) {
                byte[] result = input.readNBytes(limit);
                if (input.read() != -1) {
                    throw new IOException("File exceeds read limit");
                }
                return result;
            }
        } catch (IOException e) {
            throw io(file, e);
        }
    }

    @Override
    public OutputStream newOutputStream(SpacePath file, boolean overwrite) {
        Path path = direct(file);
        try {
            regular(path, file, false);
            Files.createDirectories(path.getParent());
            if (overwrite) {
                return Files.newOutputStream(path, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE, NOFOLLOW);
            }
            return Files.newOutputStream(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, NOFOLLOW);
        } catch (IOException e) {
            throw io(file, e);
        }
    }

    @Override
    public void write(SpacePath file, byte[] data, boolean overwrite) {
        Objects.requireNonNull(data, "data");
        Path path = direct(file);
        Path temp = null;
        try {
            regular(path, file, false);
            Files.createDirectories(path.getParent());
            temp = path.resolveSibling(SpacePathSupport.TEMP_PREFIX + UUID.randomUUID());
            Files.write(temp, data, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, NOFOLLOW);
            if (overwrite) {
                operations.atomicMove(temp, path);
            } else {
                publish(temp, path, false);
            }
        } catch (IOException e) {
            cleanup(temp, e);
            throw io(file, e);
        } catch (RuntimeException e) {
            cleanup(temp, e);
            throw e;
        }
    }

    @Override
    public void createDirectories(SpacePath directory) {
        Path path = direct(directory);
        try {
            Files.createDirectories(path);
        } catch (IOException e) {
            throw io(directory, e);
        }
    }

    @Override
    public void delete(SpacePath target) {
        checkOpen();
        validate(target);
        if (!own(target.space())) {
            throw denied(target.space(), "");
        }
        Path path = resolveEntry(target);
        if (path.equals(root(target.space()))) {
            throw new SpaceAccessDeniedException("領域ルートは削除できません: " + target);
        }
        try {
            removeTree(path);
        } catch (IOException e) {
            throw io(target, e);
        }
    }

    private void transferAuthorization(SpacePath source, SpacePath target, TransferAction action) {
        checkOpen();
        validate(source);
        validate(target);
        Space from = source.space();
        Space to = target.space();
        String suffix = ": " + source + " -> " + target;
        for (Space space : List.of(from, to)) {
            if (space instanceof TempSpace && !own(space)) {
                throw denied(space, suffix);
            }
        }
        for (Space space : List.of(from, to)) {
            if (space instanceof SharedSpace && !own(space)) {
                throw denied(space, suffix);
            }
        }
        if (!own(from) && !own(to)) {
            throw denied(from, suffix);
        }
        root(from);
        root(to);
        if (from instanceof TempSpace && to instanceof TempSpace) {
            return;
        }
        String current = currentId();
        if ((!(from instanceof FunctionSpace) || !(to instanceof FunctionSpace)) && current == null) {
            throw denied(from, suffix);
        }
        String effectiveId = Objects.requireNonNull(current);
        String fromId = from instanceof FunctionSpace ? from.id() : effectiveId;
        String toId = to instanceof FunctionSpace ? to.id() : effectiveId;
        if (!fromId.equals(toId) && !spaces.policy().allows(fromId, toId, action)) {
            throw denied(from, suffix);
        }
    }

    private void transfer(SpacePath source, SpacePath target, boolean move) {
        transferAuthorization(source, target, move ? TransferAction.MOVE : TransferAction.COPY);
        Path from = resolveEntry(source);
        if (move && from.equals(root(source.space()))) {
            throw new SpaceAccessDeniedException("領域ルートは移動できません: " + source);
        }
        try {
            BasicFileAttributes attr = Files.readAttributes(from, BasicFileAttributes.class, NOFOLLOW);
            if (attr.isSymbolicLink()) {
                throw new SpaceAccessDeniedException("リンクは転送できません: " + source);
            }
            Path to = resolve(target);
            if (to.startsWith(from)) {
                throw new InvalidSpacePathException("送信先が送信元の配下です: " + target);
            }
            if (Files.exists(to, NOFOLLOW)) {
                throw new FileAlreadyExistsException(to.toString());
            }
            Files.createDirectories(to.getParent());
            if (move) {
                scanTree(from, source);
                try {
                    operations.atomicMove(from, to);
                    return;
                } catch (AtomicMoveNotSupportedException e) {
                    try {
                        copyStaged(from, to, source);
                    } catch (IOException failure) {
                        SpaceIoException error = new SpaceIoException("宛先には何も作っていません: " + target, failure);
                        for (Throwable suppressed : failure.getSuppressed()) {
                            error.addSuppressed(suppressed);
                        }
                        throw error;
                    }
                    try {
                        removeTree(from);
                    } catch (IOException failure) {
                        throw new SpaceIoException("宛先は残しています: " + target, failure);
                    }
                    return;
                }
            }
            copyStaged(from, to, source);
        } catch (IOException e) {
            throw io(source, e);
        }
    }

    @Override public void copy(SpacePath source, SpacePath target) {
        transfer(source, target, false);
    }

    @Override public void move(SpacePath source, SpacePath target) {
        transfer(source, target, true);
    }

    private static void checkChild(Path path, Path root, BasicFileAttributes attr, SpacePath logical) {
        if (attr.isSymbolicLink() || (!path.equals(root)
                && SpacePathSupport.isReserved(path.getFileName().toString()))) {
            throw new SpaceAccessDeniedException("転送できない要素があります: " + logical);
        }
    }

    private static void scanTree(Path root, SpacePath logical) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public java.nio.file.FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attr) {
                checkChild(dir, root, attr, logical);
                return java.nio.file.FileVisitResult.CONTINUE;
            }
            @Override public java.nio.file.FileVisitResult visitFile(Path file, BasicFileAttributes attr) {
                checkChild(file, root, attr, logical);
                return java.nio.file.FileVisitResult.CONTINUE;
            }
        });
    }

    private void copyStaged(Path from, Path to, SpacePath logical) throws IOException {
        Path temp = to.resolveSibling(SpacePathSupport.TEMP_PREFIX + UUID.randomUUID());
        try {
            Files.walkFileTree(from, new SimpleFileVisitor<>() {
                @Override public java.nio.file.FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attr)
                        throws IOException {
                    checkChild(dir, from, attr, logical);
                    Files.createDirectory(temp.resolve(from.relativize(dir)));
                    return java.nio.file.FileVisitResult.CONTINUE;
                }
                @Override public java.nio.file.FileVisitResult visitFile(Path file, BasicFileAttributes attr)
                        throws IOException {
                    checkChild(file, from, attr, logical);
                    if (!attr.isRegularFile()) {
                        throw new FileSystemException(file.toString(), null, "Not a regular file");
                    }
                    Files.copy(file, temp.resolve(from.relativize(file)), NOFOLLOW);
                    return java.nio.file.FileVisitResult.CONTINUE;
                }
            });
            publish(temp, to, Files.isDirectory(temp, NOFOLLOW));
        } catch (IOException | RuntimeException e) {
            cleanup(temp, e);
            throw e;
        }
    }

    private void publish(Path temp, Path target, boolean directory) throws IOException {
        if (!directory) {
            try {
                operations.createLink(target, temp);
                Files.delete(temp);
                return;
            } catch (FileAlreadyExistsException e) {
                throw e;
            } catch (UnsupportedOperationException | FileSystemException e) {
                // Fall back only if link creation itself failed.
                if (!Files.exists(temp, NOFOLLOW) || Files.exists(target, NOFOLLOW)) {
                    throw e;
                }
            }
        }
        if (Files.exists(target, NOFOLLOW)) {
            throw new FileAlreadyExistsException(target.toString());
        }
        operations.atomicMove(temp, target);
    }

    private void cleanup(@Nullable Path path, Throwable failure) {
        if (path != null && Files.exists(path, NOFOLLOW)) {
            try {
                removeTree(path);
            } catch (IOException e) {
                failure.addSuppressed(e);
            }
        }
    }

    private void removeTree(Path path) throws IOException {
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override public java.nio.file.FileVisitResult visitFile(Path file, BasicFileAttributes attr)
                    throws IOException {
                operations.delete(file);
                return java.nio.file.FileVisitResult.CONTINUE;
            }
            @Override public java.nio.file.FileVisitResult postVisitDirectory(Path dir, IOException error)
                    throws IOException {
                if (error != null) {
                    throw error;
                }
                operations.delete(dir);
                return java.nio.file.FileVisitResult.CONTINUE;
            }
        });
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        List<IOException> failures = new ArrayList<>();
        for (Path path : temps.values()) {
            if (Files.exists(path, NOFOLLOW)) {
                try {
                    removeTree(path);
                } catch (IOException e) {
                    failures.add(e);
                }
            }
        }
        temps.clear();
        if (!failures.isEmpty()) {
            SpaceIoException error = new SpaceIoException("一時領域の削除失敗: " + failures.size(), failures.get(0));
            failures.stream().skip(1).forEach(error::addSuppressed);
            throw error;
        }
    }
}
