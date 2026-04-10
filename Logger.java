package git;

import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 简单日志器。
 * 同时输出到控制台和文件，支持 DEBUG / INFO / WARN / ERROR 四个级别。
 *
 * 用法：
 *   Logger log = Logger.getLogger(Repository.class);
 *   log.info("initialized repo at {}", path);
 *   log.debug("tree hash = {}", hash);
 *   log.warn("empty commit attempted");
 *   log.error("object not found: {}", hash);
 */
public class Logger {

    // ── 级别定义 ──────────────────────────────────────────────────────────

    public enum Level {
        DEBUG(0), INFO(1), WARN(2), ERROR(3);

        final int rank;
        Level(int rank) { this.rank = rank; }
    }

    // ── 全局配置 ──────────────────────────────────────────────────────────

    private static Level      globalLevel  = Level.DEBUG;
    private static PrintWriter fileWriter   = null;
    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    /** 设置最低输出级别（低于此级别的日志会被忽略）。 */
    public static void setLevel(Level level) {
        globalLevel = level;
    }

    /**
     * 指定日志文件路径，之后的日志会同时写入该文件。
     * 追加模式，程序重启不会覆盖旧日志。
     */
    public static void setLogFile(String path) {
        try {
            Path p = Path.of(path);
            Files.createDirectories(p.getParent() == null ? Path.of(".") : p.getParent());
            fileWriter = new PrintWriter(
                new BufferedWriter(new FileWriter(path, true)), true);
        } catch (IOException e) {
            System.err.println("[Logger] cannot open log file: " + e.getMessage());
        }
    }

    /** 关闭文件写入器（程序退出前调用）。 */
    public static void close() {
        if (fileWriter != null) {
            fileWriter.close();
            fileWriter = null;
        }
    }

    // ── 实例 ──────────────────────────────────────────────────────────────

    private final String name;

    private Logger(String name) {
        this.name = name;
    }

    /** 通常传入调用类，用类名作为 logger 名称。 */
    public static Logger getLogger(Class<?> clazz) {
        return new Logger(clazz.getSimpleName());
    }

    public static Logger getLogger(String name) {
        return new Logger(name);
    }

    // ── 日志方法 ──────────────────────────────────────────────────────────

    public void debug(String msg, Object... args) { log(Level.DEBUG, msg, args); }
    public void info (String msg, Object... args) { log(Level.INFO,  msg, args); }
    public void warn (String msg, Object... args) { log(Level.WARN,  msg, args); }
    public void error(String msg, Object... args) { log(Level.ERROR, msg, args); }

    /** 带异常的重载，会在消息后追加异常信息。 */
    public void error(String msg, Throwable t) {
        log(Level.ERROR, msg + " | " + t.getClass().getSimpleName() + ": " + t.getMessage());
    }

    // ── 核心 ──────────────────────────────────────────────────────────────

    private void log(Level level, String msg, Object... args) {
        if (level.rank < globalLevel.rank) return;

        String formatted = format(msg, args);
        String line = buildLine(level, formatted);

        // 控制台：WARN / ERROR 输出到 stderr，其余到 stdout
        if (level.rank >= Level.WARN.rank) {
            System.err.println(colorize(level, line));
        } else {
            System.out.println(colorize(level, line));
        }

        // 文件：纯文本，不含 ANSI 转义码
        if (fileWriter != null) {
            fileWriter.println(line);
        }
    }

    /** 将 {} 占位符依次替换为参数。 */
    private static String format(String msg, Object[] args) {
        if (args == null || args.length == 0) return msg;
        StringBuilder sb = new StringBuilder();
        int argIdx = 0, i = 0;
        while (i < msg.length()) {
            if (i < msg.length() - 1
                    && msg.charAt(i) == '{'
                    && msg.charAt(i + 1) == '}'
                    && argIdx < args.length) {
                sb.append(args[argIdx++]);
                i += 2;
            } else {
                sb.append(msg.charAt(i++));
            }
        }
        return sb.toString();
    }

    /** 组装一行日志：时间 [级别] 名称 - 消息 */
    private String buildLine(Level level, String msg) {
        return String.format("%s [%-5s] %s - %s",
                LocalDateTime.now().format(FMT),
                level.name(),
                name,
                msg);
    }

    /** 控制台着色（ANSI）。 */
    private static String colorize(Level level, String line) {
        String code = switch (level) {
            case DEBUG -> "\033[37m";   // 灰白
            case INFO  -> "\033[32m";   // 绿
            case WARN  -> "\033[33m";   // 黄
            case ERROR -> "\033[31m";   // 红
        };
        return code + line + "\033[0m";
    }
}