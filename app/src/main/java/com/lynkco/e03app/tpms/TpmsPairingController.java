package com.lynkco.e03app.tpms;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.lynkco.e03app.data.Settings;
import com.lynkco.e03app.util.AppLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

/**
 * S2-4 快速配置流程编排（SDD 5.7.6）：
 * 读取批量导入 JSON（≤64KB）→ TpmsConfigImporter 校验 → TpmsImportPreview 预览 →
 * 用户确认后 TpmsImportPreview.confirm 原子应用 → 记录 AUDIT_PAIR 审计 → 保存配置副本。
 * 不碰 BLE/GATT；手动逐轮配对（S2-5）另行实现。
 */
public class TpmsPairingController {
    private static final String COPY_DIR = "tpms";
    private static final String COPY_FILE = "imported-config.json";

    public interface ImportCallback {
        void onPreview(TpmsImportPreview preview);

        void onRejected(String reason);
    }

    public interface ConfirmCallback {
        void onResult(TpmsPairingAudit audit);
    }

    private final Context context;
    private final Settings settings;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public TpmsPairingController(Context context, Settings settings) {
        if (context == null) {
            throw new IllegalArgumentException("context == null");
        }
        if (settings == null) {
            throw new IllegalArgumentException("settings == null");
        }
        this.context = context.getApplicationContext();
        this.settings = settings;
    }

    /**
     * 读取并校验所选 URI；成功后在主线程回调 onPreview，失败回调 onRejected（具体原因）。
     * 读取上限为 MAX_BYTES+1，超限交由 TpmsConfigImporter 返回 too_large。
     */
    public void importConfig(final String uriString, final ImportCallback callback) {
        if (callback == null) {
            return;
        }
        if (uriString == null || uriString.length() == 0) {
            postRejected(callback, "未选择配置文件");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final byte[] data;
                try {
                    data = readLimited(Uri.parse(uriString));
                } catch (IOException e) {
                    AppLog.w(AppLog.TAG_TPMS, "读取配置文件失败: " + e.getMessage());
                    postRejected(callback, "读取配置文件失败：" + e.getMessage());
                    return;
                } catch (RuntimeException e) {
                    AppLog.w(AppLog.TAG_TPMS, "读取配置文件异常: "
                            + e.getClass().getSimpleName());
                    postRejected(callback, "读取配置文件失败");
                    return;
                }
                final TpmsConfigImporter.Result result = TpmsConfigImporter.parse(data);
                if (!result.ok) {
                    String message = result.message != null && result.message.length() > 0
                            ? result.message : result.reasonCode;
                    AppLog.w(AppLog.TAG_TPMS, "快速配置拒绝: reason=" + result.reasonCode
                            + " msg=" + message);
                    postRejected(callback, message);
                    return;
                }
                final TpmsImportPreview preview = TpmsImportPreview.from(result);
                if (preview == null) {
                    postRejected(callback, "配置解析失败");
                    return;
                }
                AppLog.i(AppLog.TAG_TPMS, "快速配置预览: rows=" + preview.rows.size()
                        + " warnings=" + preview.warnings.size());
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onPreview(preview);
                    }
                });
            }
        }, "e03-tpms-import").start();
    }

    /**
     * 用户确认后应用（驻车门禁在 preview.confirm 内校验）；记录审计，成功时保存配置副本。
     */
    public void confirmImport(final TpmsImportPreview preview, final Float speedKph,
                              final ConfirmCallback callback) {
        if (preview == null || callback == null) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                long start = SystemClock.elapsedRealtime();
                TpmsPairingAudit audit = preview.confirm(settings, speedKph, 0L);
                long elapsed = SystemClock.elapsedRealtime() - start;
                final TpmsPairingAudit finalAudit = audit.withElapsedMs(elapsed);
                AppLog.i(AppLog.TAG_TPMS, finalAudit.format());
                if (finalAudit.accepted) {
                    saveCopy(preview.rawJson);
                }
                mainHandler.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onResult(finalAudit);
                    }
                });
            }
        }, "e03-tpms-apply").start();
    }

    private void postRejected(final ImportCallback callback, final String reason) {
        mainHandler.post(new Runnable() {
            @Override
            public void run() {
                callback.onRejected(reason);
            }
        });
    }

    private byte[] readLimited(Uri uri) throws IOException {
        InputStream input = context.getContentResolver().openInputStream(uri);
        if (input == null) {
            throw new IOException("无法打开文件");
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try {
            byte[] buffer = new byte[4096];
            int total = 0;
            int limit = TpmsConfigImporter.MAX_BYTES + 1;
            int count;
            while (total < limit && (count = input.read(buffer)) != -1) {
                int toWrite = Math.min(count, limit - total);
                output.write(buffer, 0, toWrite);
                total += toWrite;
            }
            return output.toByteArray();
        } finally {
            try {
                input.close();
            } catch (IOException e) {
                AppLog.w(AppLog.TAG_TPMS, "配置输入流关闭失败: " + e.getMessage());
            }
        }
    }

    /** 配置副本保存到 getFilesDir()/tpms/imported-config.json，仅用于复现与诊断。 */
    private void saveCopy(String rawJson) {
        if (rawJson == null) {
            return;
        }
        File dir = new File(context.getFilesDir(), COPY_DIR);
        if (!dir.exists() && !dir.mkdirs()) {
            AppLog.w(AppLog.TAG_TPMS, "无法创建配置副本目录");
            return;
        }
        File target = new File(dir, COPY_FILE);
        OutputStream output = null;
        try {
            output = new FileOutputStream(target);
            output.write(rawJson.getBytes(StandardCharsets.UTF_8));
            AppLog.i(AppLog.TAG_TPMS, "配置副本已保存: " + target.getAbsolutePath());
        } catch (IOException e) {
            AppLog.w(AppLog.TAG_TPMS, "配置副本保存失败: " + e.getMessage());
        } finally {
            if (output != null) {
                try {
                    output.close();
                } catch (IOException e) {
                    AppLog.w(AppLog.TAG_TPMS, "配置副本关闭失败: " + e.getMessage());
                }
            }
        }
    }
}
