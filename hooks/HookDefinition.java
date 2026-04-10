package git.hooks;

import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 一条 Hook 的定义：可以是函数处理器，也可以是 shell 命令。
 */
public class HookDefinition {

    /**
     * 函数处理器（与 command 二选一）。
     */
    final Function<HookInput, HookOutput> handler;

    /**
     * Shell 命令（与 handler 二选一）。
     */
    final String command;

    /**
     * 工具名正则匹配，仅在 toolName 非空时生效；null 表示匹配全部。
     */
    final Pattern matcher;

    /**
     * 超时毫秒数。
     */
    final long timeoutMs;

    private HookDefinition(Builder b) {
        this.handler = b.handler;
        this.command = b.command;
        this.matcher = b.matcher == null ? null : Pattern.compile(b.matcher);
        this.timeoutMs = b.timeoutMs;
    }

    public static Builder handler(Function<HookInput, HookOutput> handler) {
        return new Builder().handler(handler);
    }

    public static Builder command(String command) {
        return new Builder().command(command);
    }

    // ── Builder ────────────────────────────────────────────────────────────

    public static class Builder {
        private Function<HookInput, HookOutput> handler;
        private String command;
        private String matcher;
        private long timeoutMs = 30_000;

        public Builder handler(Function<HookInput, HookOutput> h) {
            this.handler = h;
            return this;
        }

        public Builder command(String c) {
            this.command = c;
            return this;
        }

        public Builder matcher(String regex) {
            this.matcher = regex;
            return this;
        }

        public Builder timeout(long ms) {
            this.timeoutMs = ms;
            return this;
        }

        public HookDefinition build() {
            return new HookDefinition(this);
        }
    }
}
