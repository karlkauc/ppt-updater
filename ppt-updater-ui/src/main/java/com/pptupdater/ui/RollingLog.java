package com.pptupdater.ui;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Log file that is appended to and, when it exceeds a size – also while the program is running –
 * rolls over to {@code <name>.1} (one previous file is kept).
 */
final class RollingLog extends OutputStream {

    private final Path file;
    private final long maxSize;
    private OutputStream out;
    private long size;

    RollingLog(Path file, long maxSize) throws IOException {
        this.file = file;
        this.maxSize = maxSize;
        Files.createDirectories(file.toAbsolutePath().getParent());
        open();
        if (size > maxSize) {
            roll();
        }
    }

    private void open() throws IOException {
        out = Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        size = Files.size(file);
    }

    private void roll() throws IOException {
        out.close();
        Files.move(file, file.resolveSibling(file.getFileName() + ".1"), StandardCopyOption.REPLACE_EXISTING);
        open();
    }

    @Override
    public synchronized void write(int b) throws IOException {
        out.write(b);
        size++;
    }

    @Override
    public synchronized void write(byte[] b, int off, int len) throws IOException {
        out.write(b, off, len);
        size += len;
    }

    /** Switches the file only between entries (after the line end) so that no line is split. */
    @Override
    public synchronized void flush() throws IOException {
        out.flush();
        if (size > maxSize) {
            roll();
        }
    }

    @Override
    public synchronized void close() throws IOException {
        out.close();
    }
}
