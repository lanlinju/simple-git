package git;

import java.util.*;

/**
 * 三路合并（Three-way merge）。
 *
 * 文件级：判断 base/ours/theirs 三棵 tree 中每个文件的变动情况。
 * 行级：对真正冲突的文件，用 LCS diff 找出相同行，只对有差异的区域插入冲突标记。
 */
public class Merger {

    private final ObjectStore store;

    public Merger(ObjectStore store) {
        this.store = store;
    }

    // ══════════════════════════════════════════════════════════════════════
    // 文件级三路合并
    // ══════════════════════════════════════════════════════════════════════

    public MergeResult merge(
            Map<String, String> base,
            Map<String, String> ours,
            Map<String, String> theirs) {

        Map<String, String> merged    = new TreeMap<>();
        Set<String>         conflicts = new LinkedHashSet<>();

        Set<String> allPaths = new LinkedHashSet<>();
        allPaths.addAll(base.keySet());
        allPaths.addAll(ours.keySet());
        allPaths.addAll(theirs.keySet());

        for (String path : allPaths) {
            String baseHash   = base.get(path);
            String oursHash   = ours.get(path);
            String theirsHash = theirs.get(path);

            String resolved = resolve(path, baseHash, oursHash, theirsHash, conflicts);
            if (resolved != null) merged.put(path, resolved);
        }

        return new MergeResult(merged, conflicts);
    }

    private String resolve(String path,
                           String base, String ours, String theirs,
                           Set<String> conflicts) {

        boolean oursChanged   = !Objects.equals(ours,   base);
        boolean theirsChanged = !Objects.equals(theirs, base);

        if (Objects.equals(ours, theirs)) return ours;
        if (oursChanged && !theirsChanged) return ours;
        if (!oursChanged && theirsChanged) return theirs;

        // 双方都改了 → 行级合并
        conflicts.add(path);
        byte[] conflictContent = lineMerge(base, ours, theirs);
        return store.write(conflictContent);
    }

    // ══════════════════════════════════════════════════════════════════════
    // 行级三路合并
    // ══════════════════════════════════════════════════════════════════════

    /**
     * 以 base 为基准，对 ours 和 theirs 做行级三路合并。
     *
     * 思路：
     *  1. 用 LCS 算法分别算出 base→ours、base→theirs 的 diff
     *  2. 逐段扫描，相同的区域直接输出，差异区域插入冲突标记
     */
    private byte[] lineMerge(String baseHash, String oursHash, String theirsHash) {
        List<String> base   = toLines(baseHash);
        List<String> ours   = toLines(oursHash);
        List<String> theirs = toLines(theirsHash);

        // 分别与 base 做 diff，得到每一行相对于 base 的操作序列
        List<DiffOp> oursDiff   = diff(base, ours);
        List<DiffOp> theirsDiff = diff(base, theirs);

        StringBuilder sb = new StringBuilder();

        int oi = 0, ti = 0;   // oursDiff / theirsDiff 的游标

        while (oi < oursDiff.size() || ti < theirsDiff.size()) {
            // 收集双方当前连续的 KEEP 段（相同行直接输出）
            while (oi < oursDiff.size() && theirsDiff.get(safeIdx(ti, theirsDiff)).op == Op.KEEP
                    && oursDiff.get(oi).op == Op.KEEP
                    && oursDiff.get(oi).line.equals(theirsDiff.get(ti).line)) {
                sb.append(oursDiff.get(oi).line).append("\n");
                oi++; ti++;
            }

            // 收集双方的差异段
            List<String> oursChunk   = new ArrayList<>();
            List<String> theirsChunk = new ArrayList<>();

            // 推进到下一个双方都 KEEP 的同行为止
            while (oi < oursDiff.size() || ti < theirsDiff.size()) {
                boolean oKeep = oi < oursDiff.size()   && oursDiff.get(oi).op   == Op.KEEP;
                boolean tKeep = ti < theirsDiff.size() && theirsDiff.get(ti).op == Op.KEEP;

                // 双方都 KEEP 且行内容一致 → 退出差异段
                if (oKeep && tKeep
                        && oursDiff.get(oi).line.equals(theirsDiff.get(ti).line)) break;

                if (oi < oursDiff.size()  && oursDiff.get(oi).op   != Op.DELETE) oursChunk.add(oursDiff.get(oi).line);
                if (ti < theirsDiff.size() && theirsDiff.get(ti).op != Op.DELETE) theirsChunk.add(theirsDiff.get(ti).line);

                if (oi < oursDiff.size())   oi++;
                if (ti < theirsDiff.size()) ti++;
            }

            if (!oursChunk.isEmpty() || !theirsChunk.isEmpty()) {
                // 双方差异内容一致 → 直接输出，不需要冲突标记
                if (oursChunk.equals(theirsChunk)) {
                    oursChunk.forEach(l -> sb.append(l).append("\n"));
                } else {
                    sb.append("<<<<<<< ours\n");
                    oursChunk.forEach(l -> sb.append(l).append("\n"));
                    sb.append("=======\n");
                    theirsChunk.forEach(l -> sb.append(l).append("\n"));
                    sb.append(">>>>>>> theirs\n");
                }
            }
        }

        return sb.toString().getBytes();
    }

    // ══════════════════════════════════════════════════════════════════════
    // LCS-based diff
    // ══════════════════════════════════════════════════════════════════════

    enum Op { KEEP, INSERT, DELETE }

    record DiffOp(Op op, String line) {}

    /**
     * Myers diff 的简化版：用 LCS 表算出 from→to 的最短编辑序列。
     * 返回操作列表，Op.KEEP 表示双方都有该行（用 to 的行内容）。
     */
    private List<DiffOp> diff(List<String> from, List<String> to) {
        int m = from.size(), n = to.size();

        // dp[i][j] = from[0..i) 和 to[0..j) 的 LCS 长度
        int[][] dp = new int[m + 1][n + 1];
        for (int i = m - 1; i >= 0; i--)
            for (int j = n - 1; j >= 0; j--)
                dp[i][j] = from.get(i).equals(to.get(j))
                        ? dp[i + 1][j + 1] + 1
                        : Math.max(dp[i + 1][j], dp[i][j + 1]);

        // 回溯生成 diff 操作序列
        List<DiffOp> ops = new ArrayList<>();
        int i = 0, j = 0;
        while (i < m || j < n) {
            if (i < m && j < n && from.get(i).equals(to.get(j))) {
                ops.add(new DiffOp(Op.KEEP, to.get(j)));
                i++; j++;
            } else if (j < n && (i >= m || dp[i][j + 1] >= dp[i + 1][j])) {
                ops.add(new DiffOp(Op.INSERT, to.get(j)));
                j++;
            } else {
                ops.add(new DiffOp(Op.DELETE, from.get(i)));
                i++;
            }
        }
        return ops;
    }

    // ── 工具方法 ───────────────────────────────────────────────────────────

    private List<String> toLines(String hash) {
        if (hash == null) return Collections.emptyList();
        String text = new String(store.read(hash));
        // 去掉末尾空行，避免多余空行干扰 diff
        String[] parts = text.split("\n", -1);
        List<String> lines = new ArrayList<>(Arrays.asList(parts));
        if (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) lines.remove(lines.size() - 1);
        return lines;
    }

    private int safeIdx(int idx, List<?> list) {
        return Math.min(idx, list.size() - 1);
    }
}