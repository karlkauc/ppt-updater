package com.pptupdater.ui;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

/**
 * Log-Datei, die fortgeschrieben wird und beim Überschreiten einer Größe – auch während das Programm läuft –
 * zu {@code <name>.1} wechselt (eine Vorgängerdatei bleibt erhalten).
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

    /** Wechselt die Datei nur zwischen Einträgen (nach dem Zeilenende), damit keine Zeile geteilt wird. */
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
