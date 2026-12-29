package com.lynkco.e03probe;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

/**
 * v9：无障碍服务自启通道。
 * 用户在系统设置启用（或 ADB settings 写入）后，AccessibilityManagerService
 * 会在开机后绑定本服务，从而拉起应用进程，不依赖 BOOT_COMPLETED。
 * 不读取窗口内容、不监听具体控件，仅作为系统绑定触发源。
 */
public class BootAccessibilityService extends AccessibilityService {
    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        BootTrigger.onTrigger(this, "accessibility_service");
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // 仅作触发通道，不处理事件
    }

    @Override
    public void onInterrupt() {
    }
}
