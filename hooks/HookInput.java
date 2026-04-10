package git.hooks;

import java.util.HashMap;
import java.util.Map;

/**
 * 传入 Hook 处理器的上下文数据。
 */
public class HookInput {
    public final HookEvent event;
    public final String toolName;
    public final String sessionId;
    public final String cwd;
    public final String error;
    public final Map<String, Object> extra;

    private HookInput(Builder b) {
        this.event = b.event;
        this.toolName = b.toolName;
        this.sessionId = b.sessionId;
        this.cwd = b.cwd;
        this.error = b.error;
        this.extra = Map.copyOf(b.extra);
    }

    public static Builder of(HookEvent event) {
        return new Builder(event);
    }

    public static class Builder {
        private final HookEvent event;
        private String toolName = "";
        private String sessionId = "";
        private String cwd = "";
        private String error = "";
        private final Map<String, Object> extra = new HashMap<>();

        private Builder(HookEvent event) {
            this.event = event;
        }

        public Builder toolName(String v) {
            this.toolName = v;
            return this;
        }

        public Builder sessionId(String v) {
            this.sessionId = v;
            return this;
        }

        public Builder cwd(String v) {
            this.cwd = v;
            return this;
        }

        public Builder error(String v) {
            this.error = v;
            return this;
        }

        public Builder extra(String k, Object v) {
            this.extra.put(k, v);
            return this;
        }

        public HookInput build() {
            return new HookInput(this);
        }
    }
}
