package git.tests;

import java.util.*;

public class TextDiff {

    // 差异操作类型
    enum Op {
        KEEP,   // 行相同
        DELETE, // 行仅在原文本中存在
        INSERT  // 行仅在新文本中存在
    }

    // ANSI 颜色代码
    private static final String ANSI_RESET  = "\u001B[0m";
    private static final String ANSI_RED    = "\u001B[31m";
    private static final String ANSI_GREEN  = "\u001B[32m";

    // 差异条目：操作类型 + 行内容
    static class DiffEntry {
        Op op;
        String line;
        DiffEntry(Op op, String line) {
            this.op = op;
            this.line = line;
        }

        // 普通无颜色输出（用于文件或非终端环境）
        @Override
        public String toString() {
            switch (op) {
                case KEEP:   return "  " + line;
                case DELETE: return "- " + line;
                case INSERT: return "+ " + line;
                default:     return "? " + line;
            }
        }

        // 带 ANSI 颜色的字符串（整行着色）
        public String toColoredString() {
            switch (op) {
                case KEEP:
                    return "  " + line;   // 保持行默认颜色
                case DELETE:
                    return ANSI_RED + "- " + line + ANSI_RESET;
                case INSERT:
                    return ANSI_GREEN + "+ " + line + ANSI_RESET;
                default:
                    return "? " + line;
            }
        }

        // 仅前缀着色（更接近部分 diff 工具风格）
        public String toPrefixColoredString() {
            switch (op) {
                case KEEP:
                    return "  " + line;
                case DELETE:
                    return ANSI_RED + "- " + ANSI_RESET + line;
                case INSERT:
                    return ANSI_GREEN + "+ " + ANSI_RESET + line;
                default:
                    return "? " + line;
            }
        }
    }

    /**
     * 计算两个文本之间的差异（基于 LCS 算法，按行比较）
     * @param original 原始文本行列表
     * @param revised  修改后的文本行列表
     * @return 差异条目列表（保持原顺序）
     */
    public static List<DiffEntry> diff(List<String> original, List<String> revised) {
        int m = original.size();
        int n = revised.size();

        // dp[i][j] 表示 original[0..i-1] 与 revised[0..j-1] 的 LCS 长度
        int[][] dp = new int[m + 1][n + 1];
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                if (original.get(i - 1).equals(revised.get(j - 1))) {
                    dp[i][j] = dp[i - 1][j - 1] + 1;
                } else {
                    dp[i][j] = Math.max(dp[i - 1][j], dp[i][j - 1]);
                }
            }
        }

        // 回溯构造 diff 操作列表
        List<DiffEntry> result = new ArrayList<>();
        int i = m, j = n;
        while (i > 0 && j > 0) {
            if (original.get(i - 1).equals(revised.get(j - 1))) {
                // 行相同，保留
                result.add(new DiffEntry(Op.KEEP, original.get(i - 1)));
                i--;
                j--;
            } else if (dp[i - 1][j] > dp[i][j - 1]) {
                // 原文件中的行被删除
                result.add(new DiffEntry(Op.DELETE, original.get(i - 1)));
                i--;
            } else {
                // 新文件中的行被插入
                result.add(new DiffEntry(Op.INSERT, revised.get(j - 1)));
                j--;
            }
        }

        // 处理剩余行
        while (i > 0) {
            result.add(new DiffEntry(Op.DELETE, original.get(i - 1)));
            i--;
        }
        while (j > 0) {
            result.add(new DiffEntry(Op.INSERT, revised.get(j - 1)));
            j--;
        }

        // 回溯时是从后向前添加的，需要反转顺序
        Collections.reverse(result);
        return result;
    }

    // 示例：比较两个简单的文本
    public static void main(String[] args) {
        List<String> original = Arrays.asList(
            "Hello world",
            "This is line two",
            "This line will be removed",
            "Common line",
            "End"
        );
        List<String> revised = Arrays.asList(
            "Hello world",
            "This is line two (modified)",
            "Common line",
            "A brand new line",
            "End"
        );

        List<DiffEntry> diffResult = diff(original, revised);
        for (DiffEntry entry : diffResult) {
            System.out.println(entry);
        }

        System.out.println("\n========== 带 ANSI 颜色输出 ==========");

        for (DiffEntry entry : diffResult) {
            System.out.println(entry.toColoredString());
        }

    }
}