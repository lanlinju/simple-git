package git;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;

/**
 * Content-addressable object store.
 * Objects are stored under .gitlet/objects/<first-2-chars>/<remaining-38-chars>
 * (mirrors real Git's loose object layout).
 *
 * Supported object types: blob, commit (stored as raw bytes).
 */
public class ObjectStore {

    private final Path objectsDir;

    public ObjectStore(Path gitDir) {
        this.objectsDir = gitDir.resolve("objects");
    }

    // ── write ──────────────────────────────────────────────────────────────

    /**
     * Store arbitrary bytes; returns their SHA-1 hex string.
     * Idempotent: writing the same content twice is harmless.
     */
    public String write(byte[] data) {
        String hash = sha1(data);
        Path target = pathFor(hash);
        if (!Files.exists(target)) {
            try {
                Files.createDirectories(target.getParent());
                Files.write(target, data);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }
        return hash;
    }

    /** Convenience: write a file as a blob and return its hash. */
    public String writeBlob(Path file) {
        try {
            return write(Files.readAllBytes(file));
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    // ── read ───────────────────────────────────────────────────────────────

    public byte[] read(String hash) {
        try {
            return Files.readAllBytes(pathFor(hash));
        } catch (IOException e) {
            throw new RuntimeException("Object not found: " + hash, e);
        }
    }

    public boolean exists(String hash) { return Files.exists(pathFor(hash)); }

    // ── helpers ────────────────────────────────────────────────────────────

    private Path pathFor(String hash) {
        return objectsDir.resolve(hash.substring(0, 2)).resolve(hash.substring(2));
    }

    public static String sha1(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }
}
