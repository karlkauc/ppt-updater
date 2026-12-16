package com.pptupdater.core.pptx;

import static com.pptupdater.core.i18n.I18n.tr;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import org.apache.poi.poifs.crypt.Decryptor;
import org.apache.poi.poifs.crypt.EncryptionInfo;
import org.apache.poi.poifs.crypt.EncryptionMode;
import org.apache.poi.poifs.crypt.Encryptor;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;

/**
 * Kennwortschutz wie „Mit Kennwort verschlüsseln“ in PowerPoint (Agile Encryption, AES-256). Die Datei ist dann ein
 * verschlüsselter Container; PowerPoint fragt beim Öffnen nach dem Kennwort.
 */
public final class Encryption {

    private Encryption() {
    }

    /** Verschlüsselt eine PowerPoint-Datei (als Bytes) und schreibt sie in {@code out}. */
    public static void encrypt(byte[] pptx, String password, OutputStream out) throws IOException {
        try (POIFSFileSystem fs = new POIFSFileSystem()) {
            EncryptionInfo info = new EncryptionInfo(EncryptionMode.agile);
            Encryptor encryptor = info.getEncryptor();
            encryptor.confirmPassword(password);
            try (OutputStream data = encryptor.getDataStream(fs)) {
                data.write(pptx);
            } catch (GeneralSecurityException e) {
                throw new IOException(tr("Verschlüsselung fehlgeschlagen: %s", e.getMessage()), e);
            }
            fs.writeFilesystem(out);
        }
    }

    /** true, wenn die Datei verschlüsselt ist (OLE-Container statt ZIP). */
    public static boolean isEncrypted(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] head = in.readNBytes(4);
            return head.length == 4 && (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF
                    && (head[2] & 0xFF) == 0x11 && (head[3] & 0xFF) == 0xE0;
        }
    }

    /**
     * Entschlüsselt in eine temporäre Datei (z. B. für die PDF-Erzeugung); der Aufrufer löscht sie.
     *
     * @throws IOException bei falschem Kennwort oder unlesbarer Datei
     */
    public static Path decryptToTemp(Path file, String password) throws IOException {
        try (POIFSFileSystem fs = new POIFSFileSystem(file.toFile(), true)) {
            Decryptor decryptor = Decryptor.getInstance(new EncryptionInfo(fs));
            if (!decryptor.verifyPassword(password)) {
                throw new IOException(tr("Kennwort für %s falsch", file.getFileName()));
            }
            Path temp = Files.createTempFile("ppt-updater-", ".pptx");
            try (InputStream in = decryptor.getDataStream(fs)) {
                Files.copy(in, temp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return temp;
        } catch (GeneralSecurityException e) {
            throw new IOException(tr("Entschlüsselung fehlgeschlagen: %s", e.getMessage()), e);
        }
    }
}
