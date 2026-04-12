package git;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Represents a commit object.
 * Format stored on disk:
 *   tree <treeHash>\n
 *   parent <hash>\n        (0..N lines; merge commit has two)
 *   author <author>\n
 *   timestamp <epoch>\n
 *   \n
 *   <message>\n
 */
public class Commit {

    private final String       treeHash;
    private final List<String> parentHashes;   // root=0, normal=1, merge=2
    private final String       author;
    private final long         timestamp;
    private final String       message;
    private       String       hash;

    /** Normal commit (0 or 1 parent). */
    public Commit(String treeHash, String parentHash, String author, String message) {
        this(treeHash,
                parentHash == null ? Collections.emptyList() : List.of(parentHash),
                author, message, Instant.now().getEpochSecond());
    }

    /** Merge commit (two parents). */
    public Commit(String treeHash, String parent1, String parent2, String author, String message) {
        this(treeHash, List.of(parent1, parent2), author, message, Instant.now().getEpochSecond());
    }

    private Commit(String treeHash, List<String> parentHashes,
                   String author, String message, long timestamp) {
        this.treeHash     = treeHash;
        this.parentHashes = List.copyOf(parentHashes);
        this.author       = author;
        this.message      = message;
        this.timestamp    = timestamp;
        this.hash         = computeHash();
    }

    public byte[] toBytes() {
        StringBuilder sb = new StringBuilder();
        sb.append("tree ").append(treeHash).append("\n");
        for (String p : parentHashes) sb.append("parent ").append(p).append("\n");
        sb.append("author ").append(author).append("\n");
        sb.append("timestamp ").append(timestamp).append("\n");
        sb.append("\n");
        sb.append(message).append("\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public static Commit fromBytes(byte[] data, String hash) {
        String[] lines = new String(data, StandardCharsets.UTF_8).split("\n", -1);

        String       treeHash  = null, author = null;
        List<String> parents   = new ArrayList<>();
        long         timestamp = 0;
        StringBuilder msgBuf   = new StringBuilder();
        boolean inBody = false;

        for (String line : lines) {
            if (inBody)                              msgBuf.append(line).append("\n");
            else if (line.isEmpty())                 inBody = true;
            else if (line.startsWith("tree "))       treeHash  = line.substring(5).trim();
            else if (line.startsWith("parent "))     parents.add(line.substring(7).trim());
            else if (line.startsWith("author "))     author    = line.substring(7).trim();
            else if (line.startsWith("timestamp "))  timestamp = Long.parseLong(line.substring(10).trim());
        }

        Commit c = new Commit(treeHash, parents, author,
                msgBuf.toString().stripTrailing(), timestamp);
        c.hash = hash;
        return c;
    }

    private String computeHash() {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] digest = md.digest(toBytes());
            StringBuilder hex = new StringBuilder();
            for (byte b : digest) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public String       getHash()         { return hash; }
    public String       getTreeHash()     { return treeHash; }
    public List<String> getParentHashes() { return parentHashes; }
    /** Compat: returns first parent or null. */
    public String       getParentHash()   { return parentHashes.isEmpty() ? null : parentHashes.get(0); }
    public boolean      isMergeCommit()   { return parentHashes.size() >= 2; }
    public String       getAuthor()       { return author; }
    public long         getTimestamp()    { return timestamp; }
    public String       getMessage()      { return message; }
}