package com.seagull.qqlite;

import android.content.SharedPreferences;
import io.github.libxposed.api.XposedInterface;

public final class OptConfig {
    public static final String PREF_NAME = "qqlite_prefs";

    public boolean trimStartupTasks = true;
    public boolean blockMiniProgram = true;
    public boolean blockHeavyModules = true;     // 频道/小世界/ZPlan/脑洞秀/漫剧
    public boolean blockAdsAndTrackers = true;   // 广告SDK/Bugly/RMonitor/QNE/OPR
    public boolean lazyLoadLocationMap = true;   // 地图与定位按需加载
    public boolean lazyDynamicQzoneTab = true;   // 动态Tab直达空间动态(按需加载)
    public boolean cleanDrawerUi = true;         // 侧滑抽屉隐藏会员/装扮/免流量/QQ秀/天气

    public static OptConfig loadForXposed(XposedInterface xp) {
        OptConfig cfg = new OptConfig();
        if (xp == null) {
            return cfg;
        }
        try {
            SharedPreferences sp = xp.getRemotePreferences(PREF_NAME);
            if (sp != null) {
                cfg.trimStartupTasks = sp.getBoolean("trim_startup_tasks", true);
                cfg.blockMiniProgram = sp.getBoolean("block_mini_program", true);
                cfg.blockHeavyModules = sp.getBoolean("block_heavy_modules", true);
                cfg.blockAdsAndTrackers = sp.getBoolean("block_ads_and_trackers", true);
                cfg.lazyLoadLocationMap = sp.getBoolean("lazy_load_location_map", true);
                cfg.lazyDynamicQzoneTab = sp.getBoolean("lazy_dynamic_qzone_tab", true);
                cfg.cleanDrawerUi = sp.getBoolean("clean_drawer_ui", true);
            }
        } catch (Throwable t) {
            HookEntry.logError("Failed to load remote preferences", t);
        }
        return cfg;
    }
}
