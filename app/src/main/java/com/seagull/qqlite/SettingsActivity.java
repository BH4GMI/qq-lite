package com.seagull.qqlite;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;
import java.util.ArrayList;
import java.util.List;

public class SettingsActivity extends Activity {
    private static final String QQ_PKG = "com.tencent.mobileqq";

    private SharedPreferences remotePrefs;
    private boolean isDark;

    private int cBg;
    private int cCard;
    private int cBorder;
    private int cTitle;
    private int cSub;
    private int cAccent;
    private int cTrackOff;
    private int cSuccessBg;
    private int cSuccessFg;
    private int cWarnBg;
    private int cWarnFg;

    private View statusDot;
    private TextView statusText;
    private LinearLayout statusPill;
    private final List<SwitchBinding> bindings = new ArrayList<>();

    private static final class SwitchBinding {
        final Switch sw;
        final String key;
        final boolean defVal;

        SwitchBinding(Switch sw, String key, boolean defVal) {
            this.sw = sw;
            this.key = key;
            this.defVal = defVal;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        initColors();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(cBg);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(28));

        // 1. Hero Header Card
        root.addView(buildHeroCard());

        // 2. Group: 性能与按需加载
        root.addView(buildSectionLabel("启动加速与按需加载"));
        LinearLayout cardPerf = buildCard();
        addSwitchRow(cardPerf, "冷启动 DAG 任务裁剪",
                "跳过 24 项非核心初始化任务（RFW、QShadow、Beacon、DtSdk、Rdm 等），保留依赖链不断裂",
                "trim_startup_tasks", true, false);
        addSwitchRow(cardPerf, "地图与定位引擎按需加载",
                "冷启动与后台拦截 txmapengine、tencentloc 及静默定位，仅打开位置界面时放行",
                "lazy_load_location_map", true, false);
        addSwitchRow(cardPerf, "「动态」Tab 直达空间动态",
                "跳过动态聚合页，点击底部动态直接加载 QQ 空间好友动态，不点不加载",
                "lazy_dynamic_qzone_tab", true, true);
        root.addView(cardPerf);

        // 3. Group: 重型功能删除
        root.addView(buildSectionLabel("重型模块与广告删除"));
        LinearLayout cardBlock = buildCard();
        addSwitchRow(cardBlock, "彻底删除小程序 / 小游戏 / 经典农场",
                "封死入口跳转、禁止拉起 Ilink2Service 及 :mini/:wxa 子进程，移除消息页下拉二楼抽屉",
                "block_mini_program", true, false);
        addSwitchRow(cardBlock, "屏蔽频道 / 小世界 / ZPlan / 脑洞秀 / 漫剧",
                "禁用对应后台初始化、推送中心及 ZPlan SO 加载，降低常驻内存占用",
                "block_heavy_modules", true, false);
        addSwitchRow(cardBlock, "屏蔽广告 SDK 与端侧推理监控",
                "拦截 GDT/Tangram 广告、QNE/OPR 端侧视觉推理及非核心监控上报",
                "block_ads_and_trackers", true, true);
        root.addView(cardBlock);

        // 4. Group: 界面净化
        root.addView(buildSectionLabel("界面净化"));
        LinearLayout cardUi = buildCard();
        addSwitchRow(cardUi, "精简侧滑抽屉多余入口",
                "自动隐藏「会员中心」「个性装扮」「免流量」「创建QQ秀」及底部城市天气",
                "clean_drawer_ui", true, true);
        root.addView(cardUi);

        // 5. Bottom Actions
        root.addView(buildActionRow());

        // 6. Footer Hint
        TextView footer = new TextView(this);
        footer.setText("修改开关后，强行停止并重新打开 QQ 即可生效");
        footer.setTextColor(cSub);
        footer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(16), 0, 0);
        root.addView(footer);

        scroll.addView(root);
        setContentView(scroll);

        connectXposedService();
    }

    private void initColors() {
        int nightMask = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        isDark = nightMask == Configuration.UI_MODE_NIGHT_YES;
        if (isDark) {
            cBg = 0xFF101216;
            cCard = 0xFF1B1E24;
            cBorder = 0xFF282D37;
            cTitle = 0xFFF2F4F8;
            cSub = 0xFF8F98A8;
            cAccent = 0xFF2EA6FF;
            cTrackOff = 0xFF394150;
            cSuccessBg = 0xFF143326;
            cSuccessFg = 0xFF4ADE80;
            cWarnBg = 0xFF362218;
            cWarnFg = 0xFFFB923C;
        } else {
            cBg = 0xFFF5F7FA;
            cCard = 0xFFFFFFFF;
            cBorder = 0xFFE8EDF3;
            cTitle = 0xFF181C24;
            cSub = 0xFF6B7485;
            cAccent = 0xFF0099FF;
            cTrackOff = 0xFFD0D7E2;
            cSuccessBg = 0xFFE8F7EE;
            cSuccessFg = 0xFF16A34A;
            cWarnBg = 0xFFFFF1E6;
            cWarnFg = 0xFFEA580C;
        }
    }

    private View buildHeroCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(cCard, dp(18), cBorder, dp(1)));
        card.setPadding(dp(18), dp(18), dp(18), dp(18));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(48), dp(48));
        iconLp.rightMargin = dp(14);
        icon.setLayoutParams(iconLp);
        topRow.addView(icon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView title = new TextView(this);
        title.setText("QQ极速精简");
        title.setTextColor(cTitle);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(title);

        TextView meta = new TextView(this);
        meta.setText("v" + BuildConfig.VERSION_NAME + "  ·  适配 QQ 9.3.25");
        meta.setTextColor(cSub);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        meta.setPadding(0, dp(2), 0, 0);
        titleCol.addView(meta);

        topRow.addView(titleCol);
        card.addView(topRow);

        statusPill = new LinearLayout(this);
        statusPill.setOrientation(LinearLayout.HORIZONTAL);
        statusPill.setGravity(Gravity.CENTER_VERTICAL);
        statusPill.setBackground(roundRect(cWarnBg, dp(99), 0, 0));
        statusPill.setPadding(dp(12), dp(7), dp(12), dp(7));
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillLp.topMargin = dp(14);
        statusPill.setLayoutParams(pillLp);

        statusDot = new View(this);
        statusDot.setBackground(roundRect(cWarnFg, dp(99), 0, 0));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotLp.rightMargin = dp(8);
        statusDot.setLayoutParams(dotLp);
        statusPill.addView(statusDot);

        statusText = new TextView(this);
        statusText.setText("正在连接 LSPosed 服务...");
        statusText.setTextColor(cWarnFg);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        statusText.setTypeface(Typeface.DEFAULT_BOLD);
        statusPill.addView(statusText);

        card.addView(statusPill);
        return card;
    }

    private TextView buildSectionLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(cSub);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(6), dp(18), dp(6), dp(8));
        return tv;
    }

    private LinearLayout buildCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(roundRect(cCard, dp(16), cBorder, dp(1)));
        card.setPadding(dp(16), dp(4), dp(16), dp(4));
        return card;
    }

    private void addSwitchRow(LinearLayout parent, String title, String subtitle,
                              final String key, final boolean defVal, boolean isLast) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(13), 0, dp(13));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        textLp.rightMargin = dp(12);
        textCol.setLayoutParams(textLp);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextColor(cTitle);
        tvTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText(subtitle);
        tvSub.setTextColor(cSub);
        tvSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvSub.setLineSpacing(dp(2), 1.0f);
        tvSub.setPadding(0, dp(3), 0, 0);
        textCol.addView(tvSub);

        final Switch sw = new Switch(this);
        sw.setChecked(defVal);
        sw.setShowText(false);
        styleSwitch(sw);

        row.addView(textCol);
        row.addView(sw);
        row.setOnClickListener(v -> sw.toggle());
        parent.addView(row);

        bindings.add(new SwitchBinding(sw, key, defVal));

        if (!isLast) {
            View divider = new View(this);
            divider.setBackgroundColor(cBorder);
            divider.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(0.6f))));
            parent.addView(divider);
        }
    }

    private View buildActionRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(18);
        row.setLayoutParams(rowLp);

        TextView btnReset = new TextView(this);
        btnReset.setText("恢复默认");
        btnReset.setTextColor(cTitle);
        btnReset.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        btnReset.setTypeface(Typeface.DEFAULT_BOLD);
        btnReset.setGravity(Gravity.CENTER);
        btnReset.setBackground(roundRect(cCard, dp(14), cBorder, dp(1)));
        btnReset.setPadding(0, dp(13), 0, dp(13));
        LinearLayout.LayoutParams lpReset = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lpReset.rightMargin = dp(10);
        btnReset.setLayoutParams(lpReset);
        btnReset.setOnClickListener(v -> resetDefaults());

        TextView btnLaunch = new TextView(this);
        btnLaunch.setText("打开 QQ");
        btnLaunch.setTextColor(Color.WHITE);
        btnLaunch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        btnLaunch.setTypeface(Typeface.DEFAULT_BOLD);
        btnLaunch.setGravity(Gravity.CENTER);
        btnLaunch.setBackground(roundRect(cAccent, dp(14), 0, 0));
        btnLaunch.setPadding(0, dp(13), 0, dp(13));
        LinearLayout.LayoutParams lpLaunch = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
        btnLaunch.setLayoutParams(lpLaunch);
        btnLaunch.setOnClickListener(v -> launchQQ());

        row.addView(btnReset);
        row.addView(btnLaunch);
        return row;
    }

    private void connectXposedService() {
        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override
            public void onServiceBind(XposedService service) {
                remotePrefs = service.getRemotePreferences(OptConfig.PREF_NAME);
                runOnUiThread(() -> {
                    statusPill.setBackground(roundRect(cSuccessBg, dp(99), 0, 0));
                    statusDot.setBackground(roundRect(cSuccessFg, dp(99), 0, 0));
                    statusText.setTextColor(cSuccessFg);
                    statusText.setText("LSPosed 服务已连接 · 配置实时同步");

                    for (SwitchBinding b : bindings) {
                        b.sw.setOnCheckedChangeListener(null);
                        b.sw.setChecked(remotePrefs.getBoolean(b.key, b.defVal));
                        b.sw.setOnCheckedChangeListener((btn, isChecked) -> {
                            if (remotePrefs != null) {
                                remotePrefs.edit().putBoolean(b.key, isChecked).apply();
                            }
                        });
                    }
                });
            }

            @Override
            public void onServiceDied(XposedService service) {
                runOnUiThread(() -> {
                    statusPill.setBackground(roundRect(cWarnBg, dp(99), 0, 0));
                    statusDot.setBackground(roundRect(cWarnFg, dp(99), 0, 0));
                    statusText.setTextColor(cWarnFg);
                    statusText.setText("未连接 LSPosed（请在管理器启用并勾选 QQ）");
                });
            }
        });
    }

    private void resetDefaults() {
        SharedPreferences.Editor editor = remotePrefs != null ? remotePrefs.edit() : null;
        for (SwitchBinding b : bindings) {
            b.sw.setChecked(b.defVal);
            if (editor != null) {
                editor.putBoolean(b.key, b.defVal);
            }
        }
        if (editor != null) {
            editor.apply();
        }
        Toast.makeText(this, "已恢复全部推荐配置", Toast.LENGTH_SHORT).show();
    }

    private void launchQQ() {
        try {
            Intent intent = getPackageManager().getLaunchIntentForPackage(QQ_PKG);
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(intent);
            } else {
                Toast.makeText(this, "未找到 QQ 安装包", Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            Toast.makeText(this, "无法打开 QQ: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void styleSwitch(Switch sw) {
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(Color.WHITE);
        thumb.setSize(dp(20), dp(20));

        GradientDrawable trackOn = new GradientDrawable();
        trackOn.setShape(GradientDrawable.RECTANGLE);
        trackOn.setCornerRadius(dp(99));
        trackOn.setColor(cAccent);
        trackOn.setSize(dp(44), dp(26));

        GradientDrawable trackOff = new GradientDrawable();
        trackOff.setShape(GradientDrawable.RECTANGLE);
        trackOff.setCornerRadius(dp(99));
        trackOff.setColor(cTrackOff);
        trackOff.setSize(dp(44), dp(26));

        StateListDrawable trackStates = new StateListDrawable();
        trackStates.addState(new int[]{android.R.attr.state_checked}, trackOn);
        trackStates.addState(new int[]{}, trackOff);

        sw.setThumbDrawable(thumb);
        sw.setTrackDrawable(trackStates);
        sw.setPadding(dp(2), dp(2), dp(2), dp(2));
    }

    private GradientDrawable roundRect(int fillColor, int radiusPx, int strokeColor, int strokeWidthPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(radiusPx);
        if (strokeWidthPx > 0 && strokeColor != 0) {
            gd.setStroke(strokeWidthPx, strokeColor);
        }
        return gd;
    }

    private int dp(float val) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, val, getResources().getDisplayMetrics()));
    }
}
