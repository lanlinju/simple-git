package git.hooks;

/**
 * Hook 处理器的返回值。
 */
public class HookOutput {
    /**
     * 追加到会话的消息，空字符串表示无消息。
     */
    public final String message;
    /**
     * 是否阻止当前操作继续执行。
     */
    public final boolean block;

    public HookOutput(String message, boolean block) {
        this.message = message == null ? "" : message;
        this.block = block;
    }

    public static HookOutput message(String msg) {
        return new HookOutput(msg, false);
    }

    public static HookOutput block(String reason) {
        return new HookOutput(reason, true);
    }

    public static HookOutput empty() {
        return new HookOutput("", false);
    }

    public boolean hasMessage() {
        return !message.isEmpty();
    }

    @Override
    public String toString() {
        return "HookOutput{block=" + block + ", message='" + message + "'}";
    }
}
