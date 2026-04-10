package git;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * The staging area (index).
 * Maps relative file path → blob SHA-1.
 * Persisted as a simple text file: one "path hash" line per entry.
 */
public class Index {

    private final Path indexFile;
    // path → blobHash
    private final Map<String, String> entries = new TreeMap<>();

    public Index(Path gitDir) {
        this.indexFile = gitDir.resolve("index");
        load();
    }

    // ── public API ─────────────────────────────────────────────────────────

    public void add(String path, String blobHash) {
        entries.put(path, blobHash);
        save();
    }

    public void remove(String path) {
        entries.remove(path);
        save();
    }

    /** Replace all entries with the given snapshot (used by checkout). */
    public void reset(Map<String, String> snapshot) {
        entries.clear();
        entries.putAll(snapshot);
        save();
    }

    public Map<String, String> getEntries() {
        return Collections.unmodifiableMap(entries);
    }

    public boolean contains(String path) { return entries.containsKey(path); }
    public String  getHash(String path)  { return entries.get(path); }

    // ── persistence ────────────────────────────────────────────────────────

    private void load() {
        if (!Files.exists(indexFile)) return;
        try {
            for (String line : Files.readAllLines(indexFile)) {
                String[] parts = line.split(" ", 2);
                if (parts.length == 2) entries.put(parts[0], parts[1]);
            }
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private void save() {
        try {
            List<String> lines = new ArrayList<>();
            entries.forEach((path, hash) -> lines.add(path + " " + hash));
            Files.write(indexFile, lines);
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }
}
