package com.pptupdater.core.secret;

import static com.pptupdater.core.i18n.I18n.tr;

import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Windows-Anmeldeinformationsverwaltung über die Win32-API ({@code CredReadW}, {@code CredWriteW},
 * {@code CredDeleteW}). Einträge sind „generische Anmeldeinformationen“ und erscheinen in der
 * Systemsteuerung unter „Windows-Anmeldeinformationen“. Das Passwort wird wie von Windows selbst als
 * UTF-16LE gespeichert.
 */
public final class WindowsCredentialStore implements SecretStore {

    private static final int CRED_TYPE_GENERIC = 1;
    private static final int CRED_PERSIST_LOCAL_MACHINE = 2;
    private static final int ERROR_NOT_FOUND = 1168;

    /** Die benötigten Funktionen aus Advapi32.dll. */
    interface CredApi extends StdCallLibrary {
        boolean CredReadW(WString target, int type, int flags, PointerByReference credential);

        boolean CredWriteW(Credential credential, int flags);

        boolean CredDeleteW(WString target, int type, int flags);

        void CredFree(Pointer buffer);
    }

    /** Win32-Struktur CREDENTIALW. */
    @Structure.FieldOrder({"Flags", "Type", "TargetName", "Comment", "LastWrittenLow", "LastWrittenHigh",
        "CredentialBlobSize", "CredentialBlob", "Persist", "AttributeCount", "Attributes", "TargetAlias",
        "UserName"})
    public static final class Credential extends Structure {
        public int Flags;
        public int Type;
        public WString TargetName;
        public WString Comment;
        public int LastWrittenLow;
        public int LastWrittenHigh;
        public int CredentialBlobSize;
        public Pointer CredentialBlob;
        public int Persist;
        public int AttributeCount;
        public Pointer Attributes;
        public WString TargetAlias;
        public WString UserName;

        public Credential() {
        }

        public Credential(Pointer p) {
            super(p);
            read();
        }
    }

    private CredApi api;

    private synchronized CredApi api() throws SecretStoreException {
        if (api == null) {
            try {
                api = Native.load("Advapi32", CredApi.class);
            } catch (UnsatisfiedLinkError | RuntimeException e) {
                throw new SecretStoreException(tr("Windows-Anmeldeinformationsverwaltung nicht erreichbar: %s",
                        e.getMessage()));
            }
        }
        return api;
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public String description() {
        return tr("Windows-Anmeldeinformationsverwaltung");
    }

    @Override
    public Optional<String> read(String key) throws SecretStoreException {
        PointerByReference ref = new PointerByReference();
        if (!api().CredReadW(new WString(key), CRED_TYPE_GENERIC, 0, ref)) {
            int error = Native.getLastError();
            if (error == ERROR_NOT_FOUND) {
                return Optional.empty();
            }
            throw new SecretStoreException(tr("Anmeldeinformation '%s' nicht lesbar (Windows-Fehler %d)", key, error));
        }
        try {
            Credential c = new Credential(ref.getValue());
            if (c.CredentialBlob == null || c.CredentialBlobSize == 0) {
                return Optional.of("");
            }
            byte[] blob = c.CredentialBlob.getByteArray(0, c.CredentialBlobSize);
            return Optional.of(new String(blob, StandardCharsets.UTF_16LE));
        } finally {
            api().CredFree(ref.getValue());
        }
    }

    @Override
    public void write(String key, String user, String secret) throws SecretStoreException {
        byte[] blob = secret.getBytes(StandardCharsets.UTF_16LE);
        Memory memory = new Memory(Math.max(1, blob.length));
        memory.write(0, blob, 0, blob.length);
        try {
            Credential c = new Credential();
            c.Type = CRED_TYPE_GENERIC;
            c.TargetName = new WString(key);
            c.Comment = new WString("PPT Updater: Passwort einer Datenquelle");
            c.CredentialBlobSize = blob.length;
            c.CredentialBlob = memory;
            c.Persist = CRED_PERSIST_LOCAL_MACHINE;
            c.UserName = user == null || user.isBlank() ? null : new WString(user);
            if (!api().CredWriteW(c, 0)) {
                throw new SecretStoreException(tr("Anmeldeinformation '%s' nicht gespeichert (Windows-Fehler %d)", key,
                        Native.getLastError()));
            }
        } finally {
            memory.clear();
            memory.close();
        }
    }

    @Override
    public void delete(String key) throws SecretStoreException {
        if (!api().CredDeleteW(new WString(key), CRED_TYPE_GENERIC, 0)) {
            int error = Native.getLastError();
            if (error != ERROR_NOT_FOUND) {
                throw new SecretStoreException(tr("Anmeldeinformation '%s' nicht gelöscht (Windows-Fehler %d)", key,
                        error));
            }
        }
    }
}
