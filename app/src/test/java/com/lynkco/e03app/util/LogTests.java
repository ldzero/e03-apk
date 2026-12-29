package com.lynkco.e03app.util;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** S0-3 日志模块 L2 测试（纯 JVM，不依赖 Android）。 */
public final class LogTests {
    private LogTests() {
    }

    public static void run() throws Exception {
        File root = new File("build/test-tmp");
        deleteRecursively(root);
        check(root.mkdirs(), "无法创建测试目录");
        testMemoryRingBuffer(new File(root, "ring"));
        testLevelsAuditAndClock(new File(root, "levels"));
        testExportAndAsyncFile(new File(root, "export"));
        testRotation(new File(root, "rotate"));
        System.out.println("LogTests: 4 cases passed; artifacts in build/test-tmp/");
    }

    private static void testMemoryRingBuffer(File dir) {
        AppLog.init(dir, new File(dir, "ext"), new FixedClock(1000L));
        for (int i = 1; i <= 2005; i++) {
            AppLog.d(AppLog.TAG_CORE, "msg-" + i);
        }
        List<AppLog.LogEntry> entries = AppLog.getEntries();
        check(entries.size() == AppLog.MAX_ENTRIES, "环形容量应为 2000，实际 " + entries.size());
        check("msg-6".equals(entries.get(0).getMessage()), "首条应为 msg-6");
        check("msg-2005".equals(entries.get(1999).getMessage()), "末条应为 msg-2005");
    }

    private static void testLevelsAuditAndClock(File dir) throws Exception {
        long now = 123456789L;
        AppLog.init(dir, new File(dir, "ext"), new FixedClock(now));
        AppLog.d(AppLog.TAG_UI, "debug");
        AppLog.i(AppLog.TAG_CORE, "info");
        AppLog.w(AppLog.TAG_TPMS, "warn");
        AppLog.e(AppLog.TAG_CAR, "error", new IllegalStateException("boom"));
        AppLog.audit(3, "0", "1", true, "1", 42L);

        List<AppLog.LogEntry> entries = AppLog.getEntries();
        check(entries.size() == 5, "应有 5 条日志");
        check(entries.get(0).getLevel() == AppLog.LEVEL_DEBUG, "级别 D");
        check(entries.get(0).getTime() == now, "应使用注入 Clock");
        check(entries.get(1).getLevel() == AppLog.LEVEL_INFO, "级别 I");
        check(entries.get(2).getLevel() == AppLog.LEVEL_WARN, "级别 W");
        check(entries.get(3).getLevel() == AppLog.LEVEL_ERROR, "级别 E");
        check(entries.get(3).getMessage().contains("boom"), "异常堆栈应写入消息");
        String audit = entries.get(4).getMessage();
        check(audit.contains("AUDIT func=3")
                && audit.contains("before=0")
                && audit.contains("target=1")
                && audit.contains("accepted=true")
                && audit.contains("after=1")
                && audit.contains("elapsedMs=42"), "审计格式不符: " + audit);
        check(entries.get(4).getTag().equals(AppLog.TAG_CAR), "审计 tag 应为 CAR");
    }

    private static void testExportAndAsyncFile(File dir) throws Exception {
        File filesDir = new File(dir, "files");
        File externalRoot = new File(dir, "external");
        AppLog.init(filesDir, externalRoot, new FixedClock(1700000000000L));
        AppLog.i(AppLog.TAG_CORE, "hello-export");
        AppLog.e(AppLog.TAG_CORE, "second-line");
        AppLog.flush();
        AppLog.flush();

        File current = new File(filesDir, "logs/app.log");
        check(current.isFile(), "日志文件应存在");
        String content = readText(current);
        check(content.contains("hello-export") && content.contains("second-line"), "日志内容不完整");

        File exported = AppLog.export();
        check(exported != null && exported.isFile(), "导出文件应存在");
        check(exported.getParentFile().getName().equals("export"), "应导出到 export/");
        check(exported.getParentFile().getParentFile().equals(externalRoot), "应位于 externalFilesDir 下");
        check(readText(exported).contains("hello-export"), "导出内容不完整");
        check(AppLog.getLastError() == null, "不应有错误: " + AppLog.getLastError());
    }

    private static void testRotation(File dir) throws Exception {
        FileLog log = new FileLog(dir, 80L);
        try {
            for (int i = 0; i < 6; i++) {
                log.write("line-" + i + "-0123456789");
            }
            log.flush();
            check(log.getLastError() == null, "轮转错误: " + log.getLastError());
            File current = log.getCurrentFile();
            File rotated = log.getRotatedFile();
            check(rotated.isFile(), "应生成 app.log.1");
            check(current.isFile(), "应保留 app.log");
            check(rotated.length() > 0L && current.length() > 0L, "轮转文件不应为空");
            check(current.length() <= 80L, "当前文件应 <= 80 字节，实际 " + current.length());
            String oldText = readText(rotated);
            String newText = readText(current);
            check(oldText.contains("line-0") && newText.contains("line-5"), "新旧文件内容顺序不符");
        } finally {
            log.close();
        }
    }

    private static String readText(File file) throws IOException {
        FileInputStream input = new FileInputStream(file);
        try {
            byte[] buffer = new byte[4096];
            int count = input.read(buffer);
            if (count <= 0) {
                return "";
            }
            return new String(buffer, 0, count, StandardCharsets.UTF_8);
        } finally {
            input.close();
        }
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        file.delete();
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FixedClock implements Clock {
        private final long value;

        FixedClock(long value) {
            this.value = value;
        }

        @Override
        public long now() {
            return value;
        }
    }
}
