package git;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

/**
 * Represents a commit object.
 * Format stored on disk:
 *   tree <treeHash>\n
 *   parent <parentHash>\n   (optional)
 *   author <author>\n
 *   timestamp <epoch>\n
 *   \n
 *   <message>\n
 */
public class Commit implements Serializable {

    private final String treeHash;      // SHA-1 of the staged tree snapshot
    private final String parentHash;    // null for root commit
    private final String author;
    private final long   timestamp;
    private final String message;
    private String hash;                // computed after construction

    public Commit(String treeHash, String parentHash, String author, String message) {
        this.treeHash   = treeHash;
        this.parentHash = parentHash;
        this.author     = author;
        this.timestamp  = Instant.now().getEpochSecond();
        this.message    = message;
        this.hash       = computeHash();
    }

    // ── serialisation ──────────────────────────────────────────────────────

    /** Serialize to a human-readable byte array (what gets hashed & stored). */
    public byte[] toBytes() {
        StringBuilder sb = new StringBuilder();
        sb.append("tree ").append(treeHash).append("\n");
        if (parentHash != null) sb.append("parent ").append(parentHash).append("\n");
        sb.append("author ").append(author).append("\n");
        sb.append("timestamp ").append(timestamp).append("\n");
        sb.append("\n");
        sb.append(message).append("\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Deserialize from bytes produced by {@link #toBytes()}. */
    public static Commit fromBytes(byte[] data, String hash) {
        String text = new String(data, StandardCharsets.UTF_8);
        String[] lines = text.split("\n", -1);

        String treeHash = null, parentHash = null, author = null;
        long timestamp = 0;
        StringBuilder msgBuf = new StringBuilder();
        boolean inBody = false;

        for (String line : lines) {
            if (inBody) {
                msgBuf.append(line).append("\n");
            } else if (line.isEmpty()) {
                inBody = true;
            } else if (line.startsWith("tree "))      treeHash  = line.substring(5).trim();
            else if (line.startsWith("parent "))      parentHash = line.substring(7).trim();
            else if (line.startsWith("author "))      author    = line.substring(7).trim();
            else if (line.startsWith("timestamp "))   timestamp = Long.parseLong(line.substring(10).trim());
        }

        String message = msgBuf.toString().stripTrailing();
        Commit c = new Commit(treeHash, parentHash, author, message);
        c.hash      = hash;
        // override auto-computed timestamp with stored one
        try {
            var f = Commit.class.getDeclaredField("timestamp");
            f.setAccessible(true);
            f.set(c, timestamp);
        } catch (Exception ignored) {}
        return c;
    }

    // ── hashing ────────────────────────────────────────────────────────────

    private String computeHash() {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(toBytes());
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    // ── getters ────────────────────────────────────────────────────────────

    public String getHash()       { return hash; }
    public String getTreeHash()   { return treeHash; }
    public String getParentHash() { return parentHash; }
    public String getAuthor()     { return author; }
    public long   getTimestamp()  { return timestamp; }
    public String getMessage()    { return message; }
}
