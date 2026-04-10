package git;

import git.hooks.HookDefinition;
import git.hooks.HookEvent;
import git.hooks.HookOutput;
import git.hooks.HookRegistry;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Core repository logic.
 * <p>
 * Directory layout under <workdir>/.gitlet/
 * objects/          – content-addressable object store (blobs & commits)
 * refs/heads/       – one file per branch, contains commit hash
 * HEAD              – "ref: refs/heads/<branch>"  or  a raw commit hash
 * index             – staging area (see Index)
 */
public class Repository {
    private static final Logger log = Logger.getLogger(Repository.class);

    private static final String DEFAULT_BRANCH = "main";
    private static final String AUTHOR = System.getProperty("user.name", "unknown");

    private final Path workDir;
    private final Path gitDir;
    private final ObjectStore store;
    private Index index;       // lazy – null until repo is initialised

    public Repository(String workDir) {
        this.workDir = Path.of(workDir);
        this.gitDir = this.workDir.resolve(".gitlet");
        this.store = new ObjectStore(gitDir);
    }

    // ══════════════════════════════════════════════════════════════════════
    // init
    // ══════════════════════════════════════════════════════════════════════

    public void init() throws IOException {
        log.info("initialized repo at {}", gitDir);
        Files.createDirectories(gitDir.resolve("objects"));
        Files.createDirectories(gitDir.resolve("refs/heads"));
        writeFile(gitDir.resolve("HEAD"), "ref: refs/heads/" + DEFAULT_BRANCH + "\n");
        this.index = new Index(gitDir);
    }

    // ══════════════════════════════════════════════════════════════════════
    // add
    // ══════════════════════════════════════════════════════════════════════

    public void add(String pathArg) throws IOException {
        ensureRepo();
        Path target = workDir.resolve(pathArg).normalize();

        if (!Files.exists(target))
            throw new IllegalArgumentException("pathspec '" + pathArg + "' did not match any files");

        if (Files.isDirectory(target)) {
            // add all files under directory recursively
            Files.walkFileTree(target, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    String rel = workDir.relativize(file).toString().replace(File.separatorChar, '/');
                    if (!rel.startsWith(".gitlet/")) {
                        String hash = store.writeBlob(file);
                        index.add(rel, hash);
                        System.out.println("add '" + rel + "'");
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } else {
            String rel = workDir.relativize(target).toString().replace(File.separatorChar, '/');
            String hash = store.writeBlob(target);
            index.add(rel, hash);
            System.out.println("add '" + rel + "'");
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // commit
    // ══════════════════════════════════════════════════════════════════════

    public String commit(String message) throws IOException {
        ensureRepo();

        if (index.getEntries().isEmpty()) {
            System.out.println("nothing to commit (create/copy files and use \"git add\" to track)");
            return null;
        }

        // Build a tree hash from the current index snapshot
        String treeHash = buildTree(index.getEntries());

        // Detect empty commit (same tree as HEAD)
        String parentHash = resolveHead();
        if (parentHash != null) {
            Commit parent = readCommit(parentHash);
            if (parent.getTreeHash().equals(treeHash)) {
                System.out.println("nothing to commit, working tree clean");
                return null;
            }
        }

        Commit commit = new Commit(treeHash, parentHash, AUTHOR, message);
        store.write(commit.toBytes());   // store under commit's hash

        // Advance current branch ref
        String branch = getCurrentBranch();
        writeRef(branch, commit.getHash());

        return commit.getHash();
    }

    // ══════════════════════════════════════════════════════════════════════
    // branch
    // ══════════════════════════════════════════════════════════════════════

    public void createBranch(String name) throws IOException {
        ensureRepo();
        String headHash = resolveHead();
        if (headHash == null) throw new IllegalStateException("Cannot create branch: no commits yet");
        Path ref = gitDir.resolve("refs/heads/" + name);
        if (Files.exists(ref)) throw new IllegalArgumentException("A branch named '" + name + "' already exists");
        writeRef(name, headHash);
    }

    public void listBranches() throws IOException {
        ensureRepo();
        String current = getCurrentBranch();
        Path headsDir = gitDir.resolve("refs/heads");
        if (!Files.exists(headsDir)) return;

        Files.list(headsDir)
                .map(p -> p.getFileName().toString())
                .sorted()
                .forEach(name -> System.out.println((name.equals(current) ? "* " : "  ") + name));
    }

    // ══════════════════════════════════════════════════════════════════════
    // checkout
    // ══════════════════════════════════════════════════════════════════════

    public void checkout(String branchName) throws IOException {
        ensureRepo();
        Path ref = gitDir.resolve("refs/heads/" + branchName);
        if (!Files.exists(ref)) throw new IllegalArgumentException("Branch '" + branchName + "' not found");

        Map<String, String> currentTree = getCurrentTree();

        // Point HEAD at the new branch
        writeFile(gitDir.resolve("HEAD"), "ref: refs/heads/" + branchName + "\n");

        // Restore working directory from that branch's commit tree
        String commitHash = readFile(ref).trim();
        if (!commitHash.isEmpty()) {
            Commit commit = readCommit(commitHash);
            Map<String, String> targetTree = readTree(commit.getTreeHash());
            restoreWorkingDir(currentTree, targetTree);
            index.reset(targetTree);
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // log
    // ══════════════════════════════════════════════════════════════════════

    public void log() throws IOException {
        ensureRepo();
        String hash = resolveHead();
        if (hash == null) {
            System.out.println("No commits yet");
            return;
        }

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault());
        while (hash != null) {
            Commit c = readCommit(hash);
            System.out.println("\033[33mcommit " + c.getHash() + "\033[0m");
            System.out.println("Author: " + c.getAuthor());
            System.out.println("Date:   " + fmt.format(Instant.ofEpochSecond(c.getTimestamp())));
            System.out.println();
            System.out.println("    " + c.getMessage());
            System.out.println();
            hash = c.getParentHash();
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // status
    // ══════════════════════════════════════════════════════════════════════

    public void status() throws IOException {
        ensureRepo();
        System.out.println("On branch " + getCurrentBranch());

        String headHash = resolveHead();
        Map<String, String> committed = headHash == null
                ? Collections.emptyMap()
                : readTree(readCommit(headHash).getTreeHash());
        Map<String, String> staged = index.getEntries();

        // --- Changes to be committed (staged vs HEAD) ---
        List<String> newFiles = new ArrayList<>(), modified = new ArrayList<>(), deleted = new ArrayList<>();
        staged.forEach((path, hash) -> {
            if (!committed.containsKey(path)) newFiles.add(path);
            else if (!committed.get(path).equals(hash)) modified.add(path);
        });
        committed.keySet().stream()
                .filter(p -> !staged.containsKey(p))
                .forEach(deleted::add);

        if (newFiles.isEmpty() && modified.isEmpty() && deleted.isEmpty()) {
            System.out.println("nothing to commit, working tree clean");
        } else {
            System.out.println("\nChanges to be committed:");
            newFiles.forEach(p -> System.out.println("\t\033[32mnew file:   " + p + "\033[0m"));
            modified.forEach(p -> System.out.println("\t\033[32mmodified:   " + p + "\033[0m"));
            deleted.forEach(p -> System.out.println("\t\033[31mdeleted:    " + p + "\033[0m"));
        }

        // --- Unstaged changes (working dir vs index) ---
        List<String> unstagedMod = new ArrayList<>(), unstagedDel = new ArrayList<>();
        staged.forEach((path, hash) -> {
            Path file = workDir.resolve(path);
            if (!Files.exists(file)) {
                unstagedDel.add(path);
                return;
            }
            try {
                String diskHash = ObjectStore.sha1(Files.readAllBytes(file));
                if (!diskHash.equals(hash)) unstagedMod.add(path);
            } catch (IOException ignored) {
            }
        });

        if (!unstagedMod.isEmpty() || !unstagedDel.isEmpty()) {
            System.out.println("\nChanges not staged for commit:");
            unstagedMod.forEach(p -> System.out.println("\t\033[31mmodified:   " + p + "\033[0m"));
            unstagedDel.forEach(p -> System.out.println("\t\033[31mdeleted:    " + p + "\033[0m"));
        }

        // --- Untracked ---
        List<String> untracked = collectUntracked(staged);
        if (!untracked.isEmpty()) {
            System.out.println("\nUntracked files:");
            untracked.forEach(p -> System.out.println("\t\033[31m" + p + "\033[0m"));
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // helpers
    // ══════════════════════════════════════════════════════════════════════

    public String getGitDir() {
        return gitDir.toAbsolutePath().toString();
    }

    public String getCurrentBranch() throws IOException {
        String head = readFile(gitDir.resolve("HEAD")).trim();
        if (head.startsWith("ref: refs/heads/")) return head.substring("ref: refs/heads/".length());
        return "(detached HEAD)";
    }

    /**
     * @return null if no commits yet
     */
    private String resolveHead() throws IOException {
        String head = readFile(gitDir.resolve("HEAD")).trim();
        if (head.startsWith("ref: ")) {
            Path refPath = gitDir.resolve(head.substring(5));
            if (!Files.exists(refPath)) return null;
            String hash = readFile(refPath).trim();
            return hash.isEmpty() ? null : hash;
        }
        return head.isEmpty() ? null : head;
    }

    private void writeRef(String branch, String hash) throws IOException {
        writeFile(gitDir.resolve("refs/heads/" + branch), hash + "\n");
    }

    // ── tree serialisation ─────────────────────────────────────────────────

    /**
     * Serialises a {path→blobHash} map into a tree blob and stores it.
     * Format: each line is "<path> <hash>\n"
     */
    private String buildTree(Map<String, String> entries) {
        StringBuilder sb = new StringBuilder();
        new TreeMap<>(entries).forEach((path, hash) -> sb.append(path).append(" ").append(hash).append("\n"));
        return store.write(sb.toString().getBytes());
    }

    /**
     * Reads a stored tree back into a map.
     */
    private Map<String, String> readTree(String treeHash) {
        Map<String, String> map = new TreeMap<>();
        String content = new String(store.read(treeHash));
        for (String line : content.split("\n")) {
            String[] parts = line.split(" ", 2);
            if (parts.length == 2) map.put(parts[0], parts[1]);
        }
        return map;
    }

    private Commit readCommit(String hash) {
        return Commit.fromBytes(store.read(hash), hash);
    }

    /**
     * Write blobs from the object store back to disk (only if content changed).
     */
    private void restoreWorkingDir(Map<String, String> currentTree, Map<String, String> targetTree) throws IOException {
        // 删除新 tree 中不存在的旧文件
        for (String oldPath : currentTree.keySet()) {
            if (!targetTree.containsKey(oldPath)) {
                Files.deleteIfExists(workDir.resolve(oldPath));
            }
        }

        for (Map.Entry<String, String> entry : targetTree.entrySet()) {
            String path = entry.getKey();
            String hash = entry.getValue();
            // 跳过内容相同的文件
            if (currentTree.containsKey(path) && hash.equals(currentTree.get(path))) {
                continue;
            }

            Path target = workDir.resolve(path);
            try {
                Files.createDirectories(target.getParent());
                Files.write(target, store.read(hash));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /**
     * Returns current HEAD tree, or empty map if no commits.
     */
    private Map<String, String> getCurrentTree() throws IOException {
        String headHash = resolveHead();
        if (headHash == null) return Collections.emptyMap();
        return readTree(readCommit(headHash).getTreeHash());
    }

    private List<String> collectUntracked(Map<String, String> staged) throws IOException {
        List<String> result = new ArrayList<>();
        if (!Files.exists(workDir)) return result;
        Files.walkFileTree(workDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) {
                return dir.equals(gitDir) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes a) {
                String rel = workDir.relativize(file).toString().replace(File.separatorChar, '/');
                if (!staged.containsKey(rel)) result.add(rel);
                return FileVisitResult.CONTINUE;
            }
        });
        Collections.sort(result);
        return result;
    }

    // ── fs utils ───────────────────────────────────────────────────────────

    private static void writeFile(Path path, String content) throws IOException {
        Files.createDirectories(path.getParent());
        Files.writeString(path, content);
    }

    private static String readFile(Path path) throws IOException {
        return Files.readString(path);
    }

    private void ensureRepo() {
        if (!Files.exists(gitDir)) throw new IllegalStateException("Not a gitlet repository. Run 'gitlet init' first.");
        if (index == null) index = new Index(gitDir);
    }

    public void setupHooks(HookRegistry hooks) {
        hooks.register(HookEvent.PRE_TOOL_USE,
                HookDefinition.handler(input -> {
                    log.info("pre tool use: {}", input.toolName);
                    ensureRepo();
                    return HookOutput.empty();
                }).matcher("^(?!init).*$").build() // 匹配不以 "init" 开头的字符串
        );
    }
}
