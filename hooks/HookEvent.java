package git.hooks;

/**
 * 所有支持的 Hook 事件。
 */
public enum HookEvent {
    PRE_TOOL_USE("PreToolUse"),
    POST_TOOL_USE("PostToolUse"),
    POST_TOOL_USE_FAILURE("PostToolUseFailure"),
    SESSION_START("SessionStart"),
    SESSION_END("SessionEnd"),
    STOP("Stop"),
    USER_PROMPT_SUBMIT("UserPromptSubmit"),
    PERMISSION_REQUEST("PermissionRequest"),
    PERMISSION_DENIED("PermissionDenied"),
    CONFIG_CHANGE("ConfigChange"),
    FILE_CHANGED("FileChanged"),
    NOTIFICATION("Notification");

    private final String value;

    HookEvent(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public static HookEvent fromString(String value) {
        for (HookEvent e : values()) {
            if (e.value.equals(value)) return e;
        }
        throw new IllegalArgumentException("Unknown hook event: " + value);
    }
}
