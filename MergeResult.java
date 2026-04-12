package git;

import java.util.Map;
import java.util.Set;

/**
 * 三路合并的结果。
 *
 * 合并逻辑：以 base（公共祖先）为基准，对每个文件：
 *
 *   ours    theirs   base    结论
 *   ──────────────────────────────────────────────────
 *   同      同       任意    → 取 ours（无变化）
 *   变      未变     base    → 取 ours
 *   未变    变       base    → 取 theirs
 *   变      变       相同值  → 冲突
 *   有      无       无      → 取 ours（新增）
 *   无      有       无      → 取 theirs（新增）
 *   无      无       有      → 双方都删了，删除
 *   有      无       有      → ours 保留，theirs 删了 → 冲突
 *   无      有       有      → ours 删了，theirs 保留 → 冲突
 */
public class MergeResult {

    /** 合并后的文件快照（path → blobHash），仅在无冲突时有效。 */
    public final Map<String, String> mergedTree;

    /** 发生冲突的文件路径集合，空表示干净合并。 */
    public final Set<String> conflicts;

    public MergeResult(Map<String, String> mergedTree, Set<String> conflicts) {
        this.mergedTree = mergedTree;
        this.conflicts  = conflicts;
    }

    public boolean hasConflicts() { return !conflicts.isEmpty(); }
}