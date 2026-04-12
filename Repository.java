package git;

import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Core repository logic.
 *
 * Directory layout under <workdir>/.gitlet/
 *   objects/          – content-addressable object store (blobs & commits)
 *   refs/heads/       – one file per branch, contains commit hash
 *   HEAD              – "ref: refs/heads/<branch>"  or  a raw commit hash
 *   index             – staging area (see Index)
 */
public class Repository {
    private static final Logger log = Logger.getLogger(Repository.class);

    private static final String DEFAULT_BRANCH = "main";
    private static final String AUTHOR         = System.getProperty("user.name", "unknown");

    private final Path       workDir;
    private final Path       gitDir;
    private final ObjectStore store;
    private       Index      index;       // lazy – null until repo is initialised

    public Repository(String workDir) {
        this.workDir = Path.of(workDir);
        this.gitDir  = this.workDir.resolve(".gitlet");
        this.store   = new ObjectStore(gitDir);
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

        if (!Files.exists(target)) throw new IllegalArgumentException("pathspec '" + pathArg + "' did not match any files");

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
            String rel  = workDir.relativize(target).toString().replace(File.separatorChar, '/');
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
        Path headsDir  = gitDir.resolve("refs/heads");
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
    // reset
    // ══════════════════════════════════════════════════════════════════════

    public enum ResetMode { SOFT, MIXED, HARD }

    /**
     * git reset [--soft | --mixed | --hard] <commit>
     *
     * 三种模式的影响范围：
     *
     *              HEAD指针   index(暂存区)   工作区文件
     *   --soft      移动        不变            不变
     *   --mixed     移动        重置            不变       (默认)
     *   --hard      移动        重置            重置
     */
    public void reset(String target, ResetMode mode) throws IOException {
        ensureRepo();

        String currentHash = resolveHead();
        if (currentHash == null)
            throw new IllegalStateException("No commits yet, nothing to reset");

        // 解析目标 commit hash（支持 HEAD~N 语法和完整/短 hash）
        String targetHash = resolveTarget(target, currentHash);
        if (targetHash == null)
            throw new IllegalArgumentException("Unknown revision: " + target);

        Commit targetCommit = readCommit(targetHash);
        Map<String, String> targetTree  = readTree(targetCommit.getTreeHash());
        Map<String, String> currentTree = readTree(readCommit(currentHash).getTreeHash());

        // 1. 移动当前分支指针到目标 commit
        String branch = getCurrentBranch();
        writeRef(branch, targetHash);
        System.out.println("HEAD is now at " + targetHash.substring(0, 7)
                + " " + targetCommit.getMessage());

        // 2. 重置 index（MIXED / HARD）
        if (mode == ResetMode.MIXED || mode == ResetMode.HARD) {
            index.reset(targetTree);
        }

        // 3. 重置工作区（HARD only）
        if (mode == ResetMode.HARD) {
            restoreWorkingDir(currentTree, targetTree);
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // log
    // ══════════════════════════════════════════════════════════════════════

    public void log() throws IOException {
        ensureRepo();
        String hash = resolveHead();
        if (hash == null) { System.out.println("No commits yet"); return; }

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
        Map<String, String> staged    = index.getEntries();

        // --- Changes to be committed (staged vs HEAD) ---
        List<String> newFiles = new ArrayList<>(), modified = new ArrayList<>(), deleted = new ArrayList<>();
        staged.forEach((path, hash) -> {
            if (!committed.containsKey(path))           newFiles.add(path);
            else if (!committed.get(path).equals(hash)) modified.add(path);
        });
        committed.keySet().stream()
                 .filter(p -> !staged.containsKey(p))
                 .forEach(deleted::add);

        if (newFiles.isEmpty() && modified.isEmpty() && deleted.isEmpty()) {
            System.out.println("nothing to commit, working tree clean");
        } else {
            System.out.println("\nChanges to be committed:");
            newFiles .forEach(p -> System.out.println("\t\033[32mnew file:   " + p + "\033[0m"));
            modified .forEach(p -> System.out.println("\t\033[32mmodified:   " + p + "\033[0m"));
            deleted  .forEach(p -> System.out.println("\t\033[31mdeleted:    " + p + "\033[0m"));
        }

        // --- Unstaged changes (working dir vs index) ---
        List<String> unstagedMod = new ArrayList<>(), unstagedDel = new ArrayList<>();
        staged.forEach((path, hash) -> {
            Path file = workDir.resolve(path);
            if (!Files.exists(file)) { unstagedDel.add(path); return; }
            try {
                String diskHash = ObjectStore.sha1(Files.readAllBytes(file));
                if (!diskHash.equals(hash)) unstagedMod.add(path);
            } catch (IOException ignored) {}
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
    // merge
    // ══════════════════════════════════════════════════════════════════════

    public void merge(String branchName) throws IOException {
        ensureRepo();

        // ── 校验 ──────────────────────────────────────────────────────────
        Path theirRef = gitDir.resolve("refs/heads/" + branchName);
        if (!Files.exists(theirRef))
            throw new IllegalArgumentException("Branch '" + branchName + "' not found");

        String ourHash   = resolveHead();
        String theirHash = readFile(theirRef).trim();

        if (ourHash == null)
            throw new IllegalStateException("Cannot merge: no commits on current branch yet");
        if (ourHash.equals(theirHash)) {
            System.out.println("Already up to date.");
            return;
        }

        // ── Fast-forward 检测 ─────────────────────────────────────────────
        // 如果 ourHash 是 theirHash 的祖先，直接移动指针即可
        if (isAncestor(ourHash, theirHash)) {
            String currentBranch = getCurrentBranch();
            writeRef(currentBranch, theirHash);

            Commit theirCommit = readCommit(theirHash);
            Map<String, String> newTree = readTree(theirCommit.getTreeHash());
            Map<String, String> oldTree = readTree(readCommit(ourHash).getTreeHash());
            restoreWorkingDir(oldTree, newTree);
            index.reset(newTree);

            System.out.println("Fast-forward");
            System.out.println("Updated branch '" + currentBranch + "' to " + theirHash.substring(0, 7));
            return;
        }

        // ── 三路合并 ──────────────────────────────────────────────────────
        String baseHash = findCommonAncestor(ourHash, theirHash);

        Map<String, String> baseTree  = baseHash == null
                ? Collections.emptyMap()
                : readTree(readCommit(baseHash).getTreeHash());
        Map<String, String> ourTree   = readTree(readCommit(ourHash).getTreeHash());
        Map<String, String> theirTree = readTree(readCommit(theirHash).getTreeHash());

        MergeResult result = new Merger(store).merge(baseTree, ourTree, theirTree);

        // 将合并结果写回工作区和暂存区
        restoreWorkingDir(ourTree, result.mergedTree);
        index.reset(result.mergedTree);

        if (result.hasConflicts()) {
            // 把冲突信息写到 .git/MERGE_HEAD，供后续 commit 使用
            writeFile(gitDir.resolve("MERGE_HEAD"), theirHash + "\n");
            writeFile(gitDir.resolve("MERGE_MSG"),
                    "Merge branch '" + branchName + "'\n");
            System.out.println("Auto-merging finished with conflicts.");
            System.out.println("CONFLICT (content): " +
                    String.join(", ", result.conflicts));
            System.out.println("Automatic merge failed; fix conflicts and then commit.");
        } else {
            // 无冲突：直接生成 merge commit
            String treeHash    = buildTree(result.mergedTree);
            String currentBranch = getCurrentBranch();
            Commit mergeCommit = new Commit(treeHash, ourHash, theirHash,
                    AUTHOR, "Merge branch '" + branchName + "'");
            store.write(mergeCommit.toBytes());
            writeRef(currentBranch, mergeCommit.getHash());
            System.out.println("Merge made by the 'ort' strategy.");
            System.out.println("[" + currentBranch + " " +
                    mergeCommit.getHash().substring(0, 7) + "] " +
                    mergeCommit.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    // helpers
    // ══════════════════════════════════════════════════════════════════════

    public String getGitDir() { return gitDir.toAbsolutePath().toString(); }

    public String getCurrentBranch() throws IOException {
        String head = readFile(gitDir.resolve("HEAD")).trim();
        if (head.startsWith("ref: refs/heads/")) return head.substring("ref: refs/heads/".length());
        return "(detached HEAD)";
    }

    /** @return null if no commits yet */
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

    // ── reset helpers ─────────────────────────────────────────────────────

    /**
     * 将用户输入的 revision 字符串解析为完整 commit hash。
     *
     * 支持格式：
     *   HEAD         → 当前 commit
     *   HEAD~1       → 上 1 个 commit（等同 HEAD^）
     *   HEAD~N       → 上 N 个 commit
     *   <full-hash>  → 直接使用
     *   <short-hash> → 前缀匹配（至少 4 位）
     */
    private String resolveTarget(String target, String headHash) {
        // HEAD~N / HEAD^
        if (target.startsWith("HEAD")) {
            int steps = 0;
            if (target.equals("HEAD")) {
                return headHash;
            } else if (target.startsWith("HEAD~")) {
                try { steps = Integer.parseInt(target.substring(5)); }
                catch (NumberFormatException e) { return null; }
            } else if (target.equals("HEAD^")) {
                steps = 1;
            } else {
                return null;
            }
            // 沿 parent 链向上走 steps 步
            String hash = headHash;
            for (int i = 0; i < steps; i++) {
                if (hash == null) return null;
                hash = readCommit(hash).getParentHash();
            }
            return hash;
        }

        // 完整 hash
        if (target.length() == 40 && store.exists(target)) return target;

        // 短 hash 前缀匹配（至少 4 位）
        if (target.length() >= 4) {
            String prefix = target.substring(0, 2);
            Path bucket = gitDir.resolve("objects").resolve(prefix);
            if (Files.exists(bucket)) {
                try {
                    return Files.list(bucket)
                            .map(p -> prefix + p.getFileName().toString())
                            .filter(h -> h.startsWith(target))
                            .findFirst()
                            .orElse(null);
                } catch (IOException ignored) {}
            }
        }
        return null;
    }

    // ── merge helpers ─────────────────────────────────────────────────────

    /**
     * BFS 寻找两个 commit 的最近公共祖先（LCA）。
     * 先收集 ours 的全部祖先集合，再从 theirs 往上找第一个命中的。
     */
    private String findCommonAncestor(String ourHash, String theirHash) {
        Set<String> ourAncestors = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        queue.add(ourHash);
        while (!queue.isEmpty()) {
            String h = queue.poll();
            if (!ourAncestors.add(h)) continue;
            Commit c = readCommit(h);
            queue.addAll(c.getParentHashes());
        }

        // 从 theirs 往上 BFS，找第一个出现在 ourAncestors 的节点
        queue.clear();
        queue.add(theirHash);
        Set<String> visited = new HashSet<>();
        while (!queue.isEmpty()) {
            String h = queue.poll();
            if (!visited.add(h)) continue;
            if (ourAncestors.contains(h)) return h;
            Commit c = readCommit(h);
            queue.addAll(c.getParentHashes());
        }
        return null;   // 无公共祖先（两棵独立历史）
    }

    /**
     * 判断 candidate 是否是 descendant 的祖先（或就是它本身）。
     * 用于 fast-forward 判断。
     */
    private boolean isAncestor(String candidate, String descendant) {
        Deque<String> queue = new ArrayDeque<>();
        queue.add(descendant);
        Set<String> visited = new HashSet<>();
        while (!queue.isEmpty()) {
            String h = queue.poll();
            if (!visited.add(h)) continue;
            if (h.equals(candidate)) return true;
            Commit c = readCommit(h);
            queue.addAll(c.getParentHashes());
        }
        return false;
    }



    /**
     * Serialises a {path→blobHash} map into a tree blob and stores it.
     * Format: each line is "<path> <hash>\n"
     */
    private String buildTree(Map<String, String> entries) {
        StringBuilder sb = new StringBuilder();
        new TreeMap<>(entries).forEach((path, hash) -> sb.append(path).append(" ").append(hash).append("\n"));
        return store.write(sb.toString().getBytes());
    }

    /** Reads a stored tree back into a map. */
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

    /** 将工作区从 oldTree 迁移到 newTree，只写有变化的文件，删除消失的文件。 */
    private void restoreWorkingDir(Map<String, String> oldTree,
                                   Map<String, String> newTree) throws IOException {
        // 删除 newTree 中不再存在的文件
        for (String path : oldTree.keySet()) {
            if (!newTree.containsKey(path)) {
                Files.deleteIfExists(workDir.resolve(path));
            }
        }
        // 写入新增或变更的文件
        for (Map.Entry<String, String> entry : newTree.entrySet()) {
            if (entry.getValue().equals(oldTree.get(entry.getKey()))) continue;
            Path target = workDir.resolve(entry.getKey());
            Files.createDirectories(target.getParent());
            Files.write(target, store.read(entry.getValue()));
        }
    }

    /** Returns current HEAD tree, or empty map if no commits. */
    private Map<String, String> getCurrentTree() throws IOException {
        String headHash = resolveHead();
        if (headHash == null) return Collections.emptyMap();
        return readTree(readCommit(headHash).getTreeHash());
    }

    private List<String> collectUntracked(Map<String, String> staged) throws IOException {
        List<String> result = new ArrayList<>();
        if (!Files.exists(workDir)) return result;
        Files.walkFileTree(workDir, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes a) {
                return dir.equals(gitDir) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file, BasicFileAttributes a) {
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
}
