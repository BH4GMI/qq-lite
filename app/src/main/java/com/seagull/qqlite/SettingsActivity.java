package com.seagull.qqlite;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public class SettingsActivity extends Activity {
    private SharedPreferences remotePrefs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("QQ极速精简 v1.0.0");

        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        final TextView status = new TextView(this);
        status.setText("正在连接 LSPosed 服务...");
        status.setPadding(0, 0, 0, pad);
        root.addView(status);

        final Switch swStartup = addSwitch(root, "冷启动任务裁剪 (加速启动)", true);
        final Switch swMini = addSwitch(root, "彻底删除小程序/小游戏", true);
        final Switch swHeavy = addSwitch(root, "精简频道/小世界/装扮(ZPlan)/群视频", true);
        final Switch swAds = addSwitch(root, "精简广告SDK/QNE/OPR/Bugly/RMonitor", true);
        final Switch swLazyLoc = addSwitch(root, "地图与定位引擎按需懒加载", true);

        scroll.addView(root);
        setContentView(scroll);

        XposedServiceHelper.registerListener(new XposedServiceHelper.OnServiceListener() {
            @Override
            public void onServiceBind(XposedService service) {
                remotePrefs = service.getRemotePreferences(OptConfig.PREF_NAME);
                runOnUiThread(() -> {
                    status.setText("LSPosed 服务已连接（修改后强行停止 QQ 生效）");
                    bindSwitch(swStartup, "trim_startup_tasks", true);
                    bindSwitch(swMini, "block_mini_program", true);
                    bindSwitch(swHeavy, "block_heavy_modules", true);
                    bindSwitch(swAds, "block_ads_and_trackers", true);
                    bindSwitch(swLazyLoc, "lazy_load_location_map", true);
                });
            }

            @Override
            public void onServiceDied(XposedService service) {
                runOnUiThread(() -> status.setText("LSPosed 服务连接断开，请检查模块是否激活"));
            }
        });
    }

    private Switch addSwitch(LinearLayout parent, String label, boolean defVal) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setChecked(defVal);
        sw.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        int vp = (int) (10 * getResources().getDisplayMetrics().density);
        sw.setPadding(0, vp, 0, vp);
        parent.addView(sw);
        return sw;
    }

    private void bindSwitch(Switch sw, final String key, boolean defVal) {
        if (remotePrefs == null) return;
        sw.setChecked(remotePrefs.getBoolean(key, defVal));
        sw.setOnCheckedChangeListener((btn, isChecked) ->
                remotePrefs.edit().putBoolean(key, isChecked).apply());
    }
}
