package com.pptupdater.core.io;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.util.UUID;

/**
 * Writes files atomically: first into a temporary file in the target folder, then renames it – there is never a half
 * written file.
 *
 * <p>Permissions: the temporary file is created like any new file (not with {@link Files#createTempFile}, which sets
 * {@code rw-------} on Linux/macOS). So {@code umask} and inherited default ACLs of the folder apply, and other
 * users – e.g. a WebDAV or file server – can read the output. If the file replaces an existing one, it takes over
 * its permissions. Windows has no POSIX permissions; nothing changes there.
 */
public final class AtomicFiles {

    /** Writes the content into the stream. */
    @FunctionalInterface
    public interface Content {
        void write(OutputStream out) throws IOException;
    }

    private AtomicFiles() {
    }

    /**
     * Writes {@code target} atomically; creates missing folders.
     *
     * @param target  target file
     * @param content writes the content
     * @throws IOException when writing or renaming
     */
    public static void write(Path target, Content content) throws IOException {
        Path dir = target.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Path tmp = dir.resolve(".ppt-updater-" + UUID.randomUUID() + ".tmp");
        try {
            try (OutputStream out = Files.newOutputStream(tmp, StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE)) {
                content.write(out);
            }
            keepPermissions(target, tmp);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Takes over the POSIX permissions of an existing target file (otherwise those of a new file stay). */
    private static void keepPermissions(Path target, Path tmp) throws IOException {
        PosixFileAttributeView view = Files.getFileAttributeView(target, PosixFileAttributeView.class);
        if (view != null && Files.isRegularFile(target)) {
            Files.setPosixFilePermissions(tmp, view.readAttributes().permissions());
        }
    }
}
