package com.lynkco.e03app.ui;

import android.app.Activity;
import android.content.Context;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.lynkco.e03app.R;

import java.util.ArrayList;
import java.util.List;

/** 设置卡片内嵌的权限引导视图：名称、状态、用途、跳转；失败显示手动路径。默认折叠，点标题展开。 */
public class PermissionCardView extends LinearLayout {
    private final List<RowHolder> rows = new ArrayList<RowHolder>();
    private TextView titleView;
    private TextView toggleView;
    private LinearLayout rowsContainer;
    private boolean expanded;

    private final class RowHolder {
        PermissionGuide.Item item;
        TextView status;
        TextView action;
        TextView manualHint;
    }

    public PermissionCardView(Context context) {
        super(context);
        init(context);
    }

    public PermissionCardView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    private void init(Context context) {
        setOrientation(VERTICAL);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(context, 48));
        header.setClickable(true);
        header.setFocusable(true);
        header.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                setExpanded(!expanded);
            }
        });

        titleView = new TextView(context);
        titleView.setTextColor(context.getColor(R.color.accent));
        titleView.setTextSize(16f);
        titleView.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        titleView.setLayoutParams(new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        header.addView(titleView);

        toggleView = new TextView(context);
        toggleView.setTextColor(context.getColor(R.color.dim));
        toggleView.setTextSize(13f);
        toggleView.setPadding(dp(context, 8), 0, 0, 0);
        header.addView(toggleView);
        addView(header);

        rowsContainer = new LinearLayout(context);
        rowsContainer.setOrientation(VERTICAL);
        addView(rowsContainer);

        for (PermissionGuide.Item item : PermissionGuide.Item.values()) {
            addRow(context, item);
        }
        setExpanded(false);
        refresh();
    }

    private void setExpanded(boolean value) {
        expanded = value;
        rowsContainer.setVisibility(value ? VISIBLE : GONE);
        toggleView.setText(value ? "收起" : "展开");
    }

    private void addRow(Context context, final PermissionGuide.Item item) {
        final RowHolder holder = new RowHolder();
        holder.item = item;

        LinearLayout rowBox = new LinearLayout(context);
        rowBox.setOrientation(VERTICAL);
        rowBox.setPadding(0, dp(context, 6), 0, dp(context, 6));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView name = new TextView(context);
        name.setText(itemTitle(item));
        name.setTextColor(context.getColor(R.color.ink));
        name.setTextSize(15f);
        name.setLayoutParams(new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        header.addView(name);

        holder.status = new TextView(context);
        holder.status.setTextSize(13f);
        holder.status.setPadding(dp(context, 4), 0, dp(context, 8), 0);
        header.addView(holder.status);

        holder.action = new TextView(context);
        holder.action.setTextSize(13f);
        holder.action.setGravity(Gravity.CENTER);
        holder.action.setMinHeight(dp(context, 48));
        holder.action.setMinWidth(dp(context, 88));
        holder.action.setPadding(dp(context, 10), 0, dp(context, 10), 0);
        holder.action.setBackgroundResource(R.drawable.bg_capsule);
        holder.action.setClickable(true);
        holder.action.setFocusable(true);
        holder.action.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View view) {
                openItem(item, holder);
            }
        });
        header.addView(holder.action);
        rowBox.addView(header);

        TextView purpose = new TextView(context);
        purpose.setText(itemPurpose(item));
        purpose.setTextColor(context.getColor(R.color.dim));
        purpose.setTextSize(13f);
        rowBox.addView(purpose);

        holder.manualHint = new TextView(context);
        holder.manualHint.setTextSize(13f);
        holder.manualHint.setTextColor(context.getColor(R.color.warn));
        holder.manualHint.setVisibility(GONE);
        rowBox.addView(holder.manualHint);

        rows.add(holder);
        rowsContainer.addView(rowBox);
    }

    private void openItem(PermissionGuide.Item item, RowHolder holder) {
        Context context = getContext();
        if (!(context instanceof Activity)) {
            showManual(holder, item);
            return;
        }
        boolean opened = PermissionGuide.open((Activity) context, item);
        if (!opened) {
            showManual(holder, item);
        } else {
            holder.manualHint.setVisibility(GONE);
            if (item != PermissionGuide.Item.LOCATION) {
                Toast.makeText(context, "请在系统页面完成授权后返回", Toast.LENGTH_SHORT).show();
            }
        }
        postDelayed(new Runnable() {
            @Override
            public void run() {
                refresh();
            }
        }, 500L);
    }

    private void showManual(RowHolder holder, PermissionGuide.Item item) {
        String path = manualPath(item);
        holder.manualHint.setText("手动路径：" + path);
        holder.manualHint.setVisibility(VISIBLE);
        Toast.makeText(getContext(), "无法自动跳转，请按页面提示手动设置", Toast.LENGTH_SHORT).show();
    }

    /** onResume 与权限回调后调用，刷新五项状态。 */
    public void refresh() {
        Context context = getContext();
        if (context == null) {
            return;
        }
        List<PermissionGuide.Status> statuses = PermissionGuide.snapshot(context);
        int grantedCount = 0;
        for (PermissionGuide.Status status : statuses) {
            RowHolder holder = findRow(status.item);
            if (holder == null) {
                continue;
            }
            if (status.granted) {
                grantedCount++;
                holder.status.setText("已授权");
                holder.status.setTextColor(context.getColor(R.color.accent));
                holder.action.setText("已授权");
                holder.action.setTextColor(context.getColor(R.color.accent));
            } else if (!status.available) {
                holder.status.setText("不可用");
                holder.status.setTextColor(context.getColor(R.color.dim));
                holder.action.setText("查看路径");
                holder.action.setTextColor(context.getColor(R.color.dim));
                holder.manualHint.setText("手动路径：" + status.manualPath);
                holder.manualHint.setVisibility(VISIBLE);
            } else {
                holder.status.setText("未授权");
                holder.status.setTextColor(context.getColor(R.color.warn));
                holder.action.setText("去授权");
                holder.action.setTextColor(context.getColor(R.color.accent));
            }
        }
        titleView.setText("权限引导（" + grantedCount + "/5 已授权）");
    }

    private RowHolder findRow(PermissionGuide.Item item) {
        for (RowHolder holder : rows) {
            if (holder.item == item) {
                return holder;
            }
        }
        return null;
    }

    private static String itemTitle(PermissionGuide.Item item) {
        if (item == PermissionGuide.Item.LOCATION) {
            return "蓝牙与定位权限";
        }
        if (item == PermissionGuide.Item.NOTIFICATION_LISTENER) {
            return "通知使用权";
        }
        if (item == PermissionGuide.Item.ACCESSIBILITY) {
            return "无障碍服务";
        }
        if (item == PermissionGuide.Item.BATTERY_OPTIMIZATION) {
            return "电池优化白名单";
        }
        return "通知权限";
    }

    private static String itemPurpose(PermissionGuide.Item item) {
        if (item == PermissionGuide.Item.LOCATION) {
            return "用于 BLE 胎压传感器扫描与连接";
        }
        if (item == PermissionGuide.Item.NOTIFICATION_LISTENER) {
            return "用于后续通知监听通道，辅助自启与场景判断";
        }
        if (item == PermissionGuide.Item.ACCESSIBILITY) {
            return "可选系统绑定通道，用于提高自启/保活成功率（不保证）";
        }
        if (item == PermissionGuide.Item.BATTERY_OPTIMIZATION) {
            return "减少系统省电策略对核心服务的限制";
        }
        return "用于显示核心服务常驻前台通知";
    }

    private static String manualPath(PermissionGuide.Item item) {
        if (item == PermissionGuide.Item.LOCATION) {
            return "系统设置 > 应用和通知 > 领克 03 车机助手 > 权限 > 位置信息 > 允许";
        }
        if (item == PermissionGuide.Item.NOTIFICATION_LISTENER) {
            return "系统设置 > 应用和通知 > 特殊应用权限 > 通知使用权 > 领克 03 车机助手 > 允许";
        }
        if (item == PermissionGuide.Item.ACCESSIBILITY) {
            return "系统设置 > 无障碍 > 已下载的服务 > 领克 03 车机助手 > 开启";
        }
        if (item == PermissionGuide.Item.BATTERY_OPTIMIZATION) {
            return "系统设置 > 电池 > 电池优化 > 领克 03 车机助手 > 不优化";
        }
        return "系统设置 > 应用和通知 > 领克 03 车机助手 > 通知 > 允许通知";
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}

