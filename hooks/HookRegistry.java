package git.hooks;

import git.Logger;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Hook 注册表，负责注册和执行所有生命周期 Hook。
 * <p>
 * 用法示例：
 * <pre>
 *   HookRegistry hooks = new HookRegistry();
 *
 *   // 注册函数 hook
 *   hooks.register(HookEvent.PRE_TOOL_USE,
 *       HookDefinition.handler(input -> {
 *           System.out.println("about to run: " + input.toolName);
 *           return HookOutput.empty();
 *       }).matcher("add|commit").build()
 *   );
 *
 *   // 触发
 *   List<HookOutput> results = hooks.execute(
 *       HookEvent.PRE_TOOL_USE,
 *       HookInput.of(HookEvent.PRE_TOOL_USE).toolName("commit").build()
 *   );
 * </pre>
 */
public class HookRegistry {

    private static final Logger log = Logger.getLogger(HookRegistry.class);

    private final Map<HookEvent, List<HookDefinition>> hooks = new EnumMap<>(HookEvent.class);

    // ── 注册 ───────────────────────────────────────────────────────────────

    public void register(HookEvent event, HookDefinition definition) {
        hooks.computeIfAbsent(event, e -> new ArrayList<>()).add(definition);
    }

    public boolean hasHooks(HookEvent event) {
        List<HookDefinition> list = hooks.get(event);
        return list != null && !list.isEmpty();
    }

    public void clear() {
        hooks.clear();
    }

    // ── 执行 ───────────────────────────────────────────────────────────────

    /**
     * 顺序执行该事件下所有匹配的 Hook，收集输出。
     * 单个 Hook 失败不影响后续执行。
     */
    public List<HookOutput> execute(HookEvent event, HookInput input) {
        List<HookDefinition> definitions = hooks.getOrDefault(event, List.of());
        List<HookOutput> results = new ArrayList<>();

        for (HookDefinition def : definitions) {
            // matcher 过滤
            if (def.matcher != null && !input.toolName.isEmpty()) {
                if (!def.matcher.matcher(input.toolName).find()) continue;
            }

            try {
                HookOutput output = def.handler != null
                        ? runHandler(def, input)
                        : runShellCommand(def, input);

                if (output != null) results.add(output);

            } catch (Exception e) {
                log.error("hook {} failed: {}", event.getValue(), e.getMessage());
            }
        }

        return results;
    }

    // ── 私有执行方法 ───────────────────────────────────────────────────────

    private HookOutput runHandler(HookDefinition def, HookInput input) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<HookOutput> future = executor.submit(() -> def.handler.apply(input));
            return future.get(def.timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            log.warn("handler hook timed out after {}ms", def.timeoutMs);
            return null;
        } finally {
            executor.shutdownNow();
        }
    }

    private HookOutput runShellCommand(HookDefinition def, HookInput input) throws Exception {
        ProcessBuilder pb = new ProcessBuilder("bash", "-c", def.command);
        pb.environment().put("HOOK_EVENT", input.event.getValue());
        pb.environment().put("HOOK_TOOL_NAME", input.toolName);
        pb.environment().put("HOOK_SESSION_ID", input.sessionId);
        pb.environment().put("HOOK_CWD", input.cwd);
        pb.redirectErrorStream(true);

        Process proc = pb.start();

        // 写 JSON 到 stdin
        try (PrintWriter writer = new PrintWriter(proc.getOutputStream())) {
            writer.println(toJson(input));
        }

        // 读 stdout
        String stdout = new String(proc.getInputStream().readAllBytes()).trim();

        boolean finished = proc.waitFor(def.timeoutMs, TimeUnit.MILLISECONDS);
        if (!finished) {
            proc.destroyForcibly();
            log.warn("shell hook timed out: {}", def.command);
            return null;
        }

        if (proc.exitValue() != 0 || stdout.isEmpty()) return null;

        // 尝试解析 JSON，否则作为普通消息
        if (stdout.startsWith("{")) {
            return parseJsonOutput(stdout);
        }
        return HookOutput.message(stdout);
    }

    // ── JSON 工具（不引入外部依赖）─────────────────────────────────────────

    private static String toJson(HookInput input) {
        return String.format(
                "{\"event\":\"%s\",\"toolName\":\"%s\",\"sessionId\":\"%s\",\"cwd\":\"%s\"}",
                input.event.getValue(), input.toolName, input.sessionId, input.cwd
        );
    }

    private static HookOutput parseJsonOutput(String json) {
        // 简单解析 "message" 和 "block" 字段，无需第三方库
        String message = extractJsonString(json, "message");
        boolean block = json.contains("\"block\":true");
        return new HookOutput(message, block);
    }

    private static String extractJsonString(String json, String key) {
        String search = "\"" + key + "\":\"";
        int start = json.indexOf(search);
        if (start == -1) return "";
        start += search.length();
        int end = json.indexOf("\"", start);
        return end == -1 ? "" : json.substring(start, end);
    }
}
