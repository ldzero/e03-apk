package com.lynkco.e03app.util;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 应用统一日志：内存环形 2000 条 + 异步文件 + logcat + 导出。 */
public final class AppLog {
    public static final int MAX_ENTRIES = 2000;
    public static final String TAG_CORE = "CORE";
    public static final String TAG_CAR = "CAR";
    public static final String TAG_TPMS = "TPMS";
    public static final String TAG_WIDGET = "WIDGET";
    public static final String TAG_UI = "UI";
    public static final String TAG_BOOT = "BOOT";

    public static final char LEVEL_DEBUG = 'D';
    public static final char LEVEL_INFO = 'I';
    public static final char LEVEL_WARN = 'W';
    public static final char LEVEL_ERROR = 'E';

    private static final Object LOCK = new Object();
    private static final ArrayDeque<LogEntry> ENTRIES = new ArrayDeque<LogEntry>();
    private static FileLog fileLog;
    private static File exportDir;
    private static volatile Clock clock = Clock.SYSTEM;
    private static volatile String lastError;
    private static volatile boolean logcatChecked;
    private static volatile Method logcatMethod;

    private AppLog() {
    }

    /** Android 入口：filesDir 通常是 getFilesDir()，externalRoot 是 getExternalFilesDir(null)。 */
    public static void init(File filesDir, File externalRoot) {
        init(filesDir, externalRoot, Clock.SYSTEM);
    }

    public static void init(File filesDir, File externalRoot, Clock customClock) {
        if (filesDir == null) {
            throw new IllegalArgumentException("filesDir == null");
        }
        File logDir = new File(filesDir, "logs");
        File targetExport = externalRoot != null
                ? new File(externalRoot, "export")
                : new File(filesDir, "export");
        FileLog old;
        synchronized (LOCK) {
            old = fileLog;
            fileLog = new FileLog(logDir);
            exportDir = targetExport;
            clock = customClock != null ? customClock : Clock.SYSTEM;
            ENTRIES.clear();
        }
        if (old != null) {
            old.close();
        }
    }

    public static void d(String tag, String message) {
        write(LEVEL_DEBUG, tag, message, null);
    }

    public static void i(String tag, String message) {
        write(LEVEL_INFO, tag, message, null);
    }

    public static void w(String tag, String message) {
        write(LEVEL_WARN, tag, message, null);
    }

    public static void e(String tag, String message) {
        write(LEVEL_ERROR, tag, message, null);
    }

    public static void e(String tag, String message, Throwable error) {
        write(LEVEL_ERROR, tag, message, error);
    }

    /** 写操作审计：func/before/target/accepted/after/elapsedMs。 */
    public static void audit(int func, String before, String target, boolean accepted,
                             String after, long elapsedMs) {
        String line = "AUDIT func=" + func
                + " before=" + String.valueOf(before)
                + " target=" + String.valueOf(target)
                + " accepted=" + accepted
                + " after=" + String.valueOf(after)
                + " elapsedMs=" + elapsedMs;
        i(TAG_CAR, line);
    }

    public static void audit(int func, int before, int target, boolean accepted,
                             int after, long elapsedMs) {
        audit(func, String.valueOf(before), String.valueOf(target), accepted,
                String.valueOf(after), elapsedMs);
    }

    private static void write(char level, String tag, String message, Throwable error) {
        String safeTag = tag == null || tag.length() == 0 ? TAG_CORE : tag;
        String text = message == null ? "" : message;
        if (error != null) {
            text = text + "\n" + stackTrace(error);
        }
        Clock currentClock = clock;
        LogEntry entry = new LogEntry(currentClock.now(), level, safeTag, text);
        String line = format(entry);
        FileLog logger;
        synchronized (LOCK) {
            ENTRIES.addLast(entry);
            while (ENTRIES.size() > MAX_ENTRIES) {
                ENTRIES.removeFirst();
            }
            logger = fileLog;
        }
        if (logger != null) {
            logger.write(line);
        }
        writeLogcat(level, safeTag, text);
    }

    private static String format(LogEntry entry) {
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
        return "[" + dateFormat.format(new Date(entry.time)) + "] "
                + entry.level + "/" + entry.tag + " " + entry.message;
    }

    private static String stackTrace(Throwable error) {
        StringWriter buffer = new StringWriter();
        PrintWriter writer = new PrintWriter(buffer);
        error.printStackTrace(writer);
        writer.flush();
        return buffer.toString().trim();
    }

    /** 返回内存日志快照，供 UI 查看。 */
    public static List<LogEntry> getEntries() {
        synchronized (LOCK) {
            return Collections.unmodifiableList(new ArrayList<LogEntry>(ENTRIES));
        }
    }

    public static void flush() {
        FileLog logger;
        synchronized (LOCK) {
            logger = fileLog;
        }
        if (logger != null) {
            logger.flush();
        }
    }

    /** 导出到 getExternalFilesDir(null)/export/e03-log-<时间>.txt，失败返回 null。 */
    public static File export() {
        FileLog logger;
        File targetDir;
        Clock currentClock;
        synchronized (LOCK) {
            logger = fileLog;
            targetDir = exportDir;
            currentClock = clock;
        }
        if (logger == null || targetDir == null) {
            lastError = "日志未初始化";
            return null;
        }
        logger.flush();
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            lastError = "无法创建导出目录: " + targetDir;
            return null;
        }
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(new Date(currentClock.now()));
        File target = new File(targetDir, "e03-log-" + stamp + ".txt");
        try {
            OutputStream output = new FileOutputStream(target);
            try {
                copyFile(logger.getRotatedFile(), output);
                copyFile(logger.getCurrentFile(), output);
            } finally {
                output.close();
            }
            return target;
        } catch (IOException e) {
            lastError = "导出失败: " + e.getMessage();
            return null;
        }
    }

    private static void copyFile(File source, OutputStream output) throws IOException {
        if (!source.exists()) {
            return;
        }
        InputStream input = new FileInputStream(source);
        try {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = input.read(buffer)) != -1) {
                output.write(buffer, 0, count);
            }
        } finally {
            input.close();
        }
    }

    public static String getLastError() {
        return lastError;
    }

    private static void writeLogcat(char level, String tag, String message) {
        Method method = resolveLogcat();
        if (method == null) {
            return;
        }
        int priority;
        switch (level) {
            case LEVEL_DEBUG:
                priority = 3;
                break;
            case LEVEL_WARN:
                priority = 5;
                break;
            case LEVEL_ERROR:
                priority = 6;
                break;
            default:
                priority = 4;
                break;
        }
        try {
            method.invoke(null, Integer.valueOf(priority), "E03/" + tag, message);
        } catch (Exception e) {
            logcatMethod = null;
            lastError = "logcat 写入失败: " + e.getMessage();
        }
    }

    private static Method resolveLogcat() {
        if (logcatChecked) {
            return logcatMethod;
        }
        synchronized (AppLog.class) {
            if (!logcatChecked) {
                try {
                    Class<?> logClass = Class.forName("android.util.Log");
                    logcatMethod = logClass.getMethod("println", int.class, String.class, String.class);
                } catch (ClassNotFoundException e) {
                    logcatMethod = null;
                } catch (NoSuchMethodException e) {
                    logcatMethod = null;
                    lastError = "logcat 接口不存在: " + e.getMessage();
                } finally {
                    logcatChecked = true;
                }
            }
        }
        return logcatMethod;
    }

    /** 不可变日志条目。 */
    public static final class LogEntry {
        private final long time;
        private final char level;
        private final String tag;
        private final String message;

        public LogEntry(long time, char level, String tag, String message) {
            this.time = time;
            this.level = level;
            this.tag = tag;
            this.message = message;
        }

        public long getTime() {
            return time;
        }

        public char getLevel() {
            return level;
        }

        public String getTag() {
            return tag;
        }

        public String getMessage() {
            return message;
        }
    }
}
