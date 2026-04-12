package git.tests;

public class LCS {

    /**
     * 计算两个字符串的最长公共子序列的长度，并返回其中一个 LCS 字符串。
     *
     * @param s1 第一个字符串
     * @param s2 第二个字符串
     * @return 最长公共子序列字符串
     */
    public static String getLCS(String s1, String s2) {
        if (s1 == null || s2 == null || s1.isEmpty() || s2.isEmpty()) {
            return "";
        }

        int m = s1.length();
        int n = s2.length();
        int[][] dp = new int[m + 1][n + 1];

        // 填充 dp 表
        for (int i = 1; i <= m; i++) {
            for (int j = 1; j <= n; j++) {
                if (s1.charAt(i - 1) == s2.charAt(j - 1)) {
                    dp[i][j] = dp[i - 1][j - 1] + 1;
                } else {
                    dp[i][j] = Math.max(dp[i - 1][j], dp[i][j - 1]);
                }
            }
        }

        // 回溯构建 LCS
        StringBuilder lcsBuilder = new StringBuilder();
        int i = m, j = n;
        while (i > 0 && j > 0) {
            if (s1.charAt(i - 1) == s2.charAt(j - 1)) {
                lcsBuilder.append(s1.charAt(i - 1));
                i--;
                j--;
            } else if (dp[i - 1][j] >= dp[i][j - 1]) {
                i--;
            } else {
                j--;
            }
        }
        return lcsBuilder.reverse().toString();
    }

    // 测试
    public static void main(String[] args) {
        String X = "ABCBDAB";
        String Y = "BDCAB";
        String lcs = getLCS(X, Y);
        System.out.println("X = " + X);
        System.out.println("Y = " + Y);
        System.out.println("一个 LCS = " + lcs);
    }
}