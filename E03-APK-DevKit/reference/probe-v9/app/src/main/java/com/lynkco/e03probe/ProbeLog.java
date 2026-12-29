package com.lynkco.e03probe;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 线程安全的探针日志：同时输出到界面、logcat、车机报告文件与模块摘要文件。
 *
 * 车机路径（getExternalFilesDir(null)）：
 *   probe-report.txt  —— 明细日志 + 各模块完整汇总结论 + 设备头 + 轮次分隔 + 崩溃堆栈
 *   probe-summary.txt —— 仅各模块汇总结论与轮次标记，便于快速判读与脚本解析
 * 用 bash debug-adb.sh collect 一键归档到本机 captures/<时间戳>/。
 */
final class ProbeLog {
    static volatile ProbeLog sInstance;
    private final StringBuilder buffer = new StringBuilder();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA);
    private TextView view;
    private Context appCtx;
    private File reportFile, summaryFile;
    private FileOutputStream reportOut, summaryOut;
    private int runSeq = 0;

    ProbeLog() {
        sInstance = this;
    }

    void attach(Context ctx, TextView tv) {
        this.view = tv;
        this.appCtx = ctx.getApplicationContext();
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        this.reportFile = new File(dir, "probe-report.txt");
        this.summaryFile = new File(dir, "probe-summary.txt");
        openStreams();
        installCrashHandler();
        writeHeader(ctx);
    }

    /** 每次写操作立即 flush，进程被杀也不丢已落盘内容。 */
    private void openStreams() {
        try {
            reportOut = new FileOutputStream(reportFile, true);
            summaryOut = new FileOutputStream(summaryFile, true);
        } catch (IOException ignored) {
            reportOut = null;
            summaryOut = null;
        }
    }

    private void closeStreams() {
        for (FileOutputStream s : new FileOutputStream[]{reportOut, summaryOut}) {
            if (s != null) {
                try {
                    s.close();
                } catch (IOException ignored) {
                }
            }
        }
        reportOut = null;
        summaryOut = null;
    }

    /** 捕获未处理异常并把堆栈写入报告，避免崩溃信息只留在 logcat 环形缓冲里。 */
    private void installCrashHandler() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                e.printStackTrace(pw);
                e("CRASH", "线程 " + t.getName() + " 未捕获异常：\n" + sw.toString());
                if (prev != null) prev.uncaughtException(t, e);
            }
        });
    }

    private String deviceHeader(Context ctx) {
        String vn = "?", vc = "?";
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            vn = pi.versionName == null ? "?" : pi.versionName;
            vc = String.valueOf(pi.versionCode);
        } catch (Exception ignored) {
        }
        return "包名=" + ctx.getPackageName() + " 版本=" + vn + " (" + vc + ")\n"
                + "Android=" + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n"
                + "厂商=" + Build.MANUFACTURER + " 机型=" + Build.MODEL
                + " Build=" + Build.ID + " 硬件=" + Build.HARDWARE + "\n";
    }

    private void writeHeader(Context ctx) {
        String head = "=== 探针报告开始 " + fmt.format(new Date()) + " ===\n"
                + deviceHeader(ctx)
                + "报告路径=" + reportPath() + "\n"
                + "摘要路径=" + (summaryFile == null ? "(不可用)" : summaryFile.getAbsolutePath()) + "\n"
                + "边界声明：默认只读；仅 WriteProbe 在显式确认（界面弹窗 / e03_confirm=YES）后执行受控写入；无网络权限\n";
        writeRaw(reportOut, head);
        writeRaw(summaryOut, "=== 报告头 " + fmt.format(new Date()) + " ===\n" + deviceHeader(ctx));
    }

    /** 轮次分隔标记，便于从长报告里切出单次「一键全部探测」。 */
    void beginRun(String label) {
        runSeq++;
        String line = "=== RUN #" + runSeq + " " + label + " " + fmt.format(new Date()) + " ===";
        writeRaw(reportOut, line + "\n");
        writeRaw(summaryOut, line + "\n");
    }

    /** 把模块返回的完整汇总文本落盘，保证「界面所见 = 报告所得」。 */
    void writeBlock(String tag, String content) {
        String body = content == null ? "(空结果)" : content;
        String begin = "=== 结果开始：" + tag + " " + fmt.format(new Date()) + " ===";
        String end = "=== 结果结束：" + tag + " ===";
        writeRaw(reportOut, begin + "\n" + body + "\n" + end + "\n");
        writeRaw(summaryOut, begin + "\n" + body + "\n" + end + "\n");
    }

    private void writeRaw(FileOutputStream out, String text) {
        if (out == null) return;
        synchronized (this) {
            try {
                out.write(text.getBytes(StandardCharsets.UTF_8));
                out.flush();
            } catch (IOException ignored) {
            }
        }
    }

    void clear() {
        closeStreams();
        synchronized (buffer) {
            buffer.setLength(0);
        }
        if (reportFile != null && reportFile.exists()) reportFile.delete();
        if (summaryFile != null && summaryFile.exists()) summaryFile.delete();
        openStreams();
        if (appCtx != null) writeHeader(appCtx);
        syncView();
    }

    void i(String tag, String msg) {
        append("I", tag, msg);
        android.util.Log.i("E03Probe/" + tag, msg);
    }

    void w(String tag, String msg) {
        append("W", tag, msg);
        android.util.Log.w("E03Probe/" + tag, msg);
    }

    void e(String tag, String msg) {
        append("E", tag, msg);
        android.util.Log.e("E03Probe/" + tag, msg);
    }

    private void append(String level, String tag, String msg) {
        String line;
        synchronized (buffer) {
            line = fmt.format(new Date()) + " [" + level + "/" + tag + "] " + msg;
            buffer.append(line).append('\n');
            if (buffer.length() > 200_000) {
                buffer.delete(0, buffer.length() - 150_000);
            }
        }
        writeRaw(reportOut, line + "\n");
        syncView();
    }

    private void syncView() {
        final String text;
        synchronized (buffer) {
            text = buffer.toString();
        }
        main.post(new Runnable() {
            @Override public void run() {
                if (view != null) {
                    view.setText(text);
                    int n = view.getLineCount();
                    if (n > 0) view.scrollTo(0, view.getLayout() == null ? 0 : view.getLayout().getLineTop(n) - view.getHeight());
                }
            }
        });
    }

    String reportPath() {
        return reportFile == null ? "(不可用)" : reportFile.getAbsolutePath();
    }

    String summaryPath() {
        return summaryFile == null ? "(不可用)" : summaryFile.getAbsolutePath();
    }

    String snapshot() {
        synchronized (buffer) {
            return buffer.toString();
        }
    }
}
