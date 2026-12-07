package com.seagull.qqlite;

import android.util.Log;
import io.github.libxposed.api.XposedModule;

public class HookEntry extends XposedModule {
    public static final String TAG = "QQLite";
    private static final String TARGET_PKG = "com.tencent.mobileqq";

    private static volatile HookEntry instance;
    private static volatile String processName = "";

    public static HookEntry getModule() {
        return instance;
    }

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        instance = this;
        processName = param.getProcessName() != null ? param.getProcessName() : "";
    }

    @Override
    public void onPackageLoaded(PackageLoadedParam param) {
        if (!TARGET_PKG.equals(param.getPackageName())) {
            return;
        }
        String proc = processName != null ? processName : "";
        log("Loaded in process: " + proc);

        OptConfig cfg = OptConfig.loadForXposed(this);
        ClassLoader cl = param.getDefaultClassLoader();

        // 所有进程均安装 SO 拦截与地图按需加载保护
        LazyLocationMapHooks.install(cl, proc, cfg);

        // 主进程核心优化（MSF 进程保持轻量化不乱动核心长连接）
        if (TARGET_PKG.equals(proc) || proc.isEmpty()) {
            StartupOptHooks.install(cl, cfg);
            ModuleBlockHooks.install(cl, cfg);
        }
    }

    public static void log(String msg) {
        if (BuildConfig.ENABLE_DIAGNOSTICS && instance != null) {
            instance.log(Log.INFO, TAG, msg);
        }
    }

    public static void logError(String msg, Throwable t) {
        if (BuildConfig.ENABLE_DIAGNOSTICS && instance != null) {
            instance.log(Log.ERROR, TAG, "[ERR] " + msg, t);
        }
    }
}
