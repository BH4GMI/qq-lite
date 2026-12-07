package com.seagull.qqlite;

import android.content.Context;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 裁剪 QQ 9.3.25 NtStartup 冷启动 DAG 中的重型/非必要任务。
 * 在 NtStartupDispatcher.c(Context, NtTask) 拦截，保留 onTaskStart/onWait/onTaskFinish
 * 仅跳过 ntTask.run(context)，确保子任务依赖链不断裂、不卡死 CountDownLatch。
 */
public final class StartupOptHooks {
    private StartupOptHooks() {}

    private static final Set<String> MINI_TASKS = new HashSet<>(Arrays.asList(
            "WxMiniInitTask",
            "WxMiniMainInitTask",
            "MiniBoxInitTask"
    ));

    private static final Set<String> HEAVY_MODULE_TASKS = new HashSet<>(Arrays.asList(
            "QShadowInitTask",
            "RFWInitTask",
            "GroupVideoInitTask",
            "BrowserPreloadTask",
            "BrowserGlobalSettingTask",
            "TabSdkInitTask",
            "NoLoginTabInitTask",
            "TuxSdkInitTask",
            "ArgusPreloadTask"
    ));

    private static final Set<String> TRACKER_MONITOR_TASKS = new HashSet<>(Arrays.asList(
            "BeaconSDKInitTask",
            "DtSdkInitTask",
            "LoadAllDtSampleConfigTask",
            "CrashInitTask",
            "NativeMonitorTask",
            "RdmInitTask",
            "MSFBuglyABTagInitTask",
            "MatrixBatteryInitTask",
            "MonitorInitTask",
            "Dex2oatMonitorTask",
            "MMKVMonitorTask",
            "RaftKitInitTask"
    ));

    public static void install(ClassLoader cl, final OptConfig cfg) {
        if (!cfg.trimStartupTasks) {
            return;
        }

        final Set<String> blocked = new HashSet<>();
        if (cfg.blockMiniProgram) {
            blocked.addAll(MINI_TASKS);
        }
        if (cfg.blockHeavyModules) {
            blocked.addAll(HEAVY_MODULE_TASKS);
        }
        if (cfg.blockAdsAndTrackers) {
            blocked.addAll(TRACKER_MONITOR_TASKS);
        }

        if (blocked.isEmpty()) {
            return;
        }

        Class<?> dispatcherCls = XpCompat.findClassIfExists("com.tencent.qqnt.startup.NtStartupDispatcher", cl);
        Class<?> ntTaskCls = XpCompat.findClassIfExists("com.tencent.qqnt.startup.task.NtTask", cl);
        if (dispatcherCls != null && ntTaskCls != null) {
            XpCompat.findAndHookMethod(dispatcherCls, "c", Context.class, ntTaskCls,
                    new XpCompat.MethodHook() {
                        @Override
                        protected void beforeHookedMethod(XpCompat.MethodParam param) {
                            Object task = param.args[1];
                            if (task == null) {
                                return;
                            }
                            String taskId = "";
                            try {
                                Object idObj = XpCompat.callMethod(task, "getTaskId");
                                if (idObj != null) {
                                    taskId = idObj.toString();
                                }
                            } catch (Throwable ignored) {}

                            if (blocked.contains(taskId)) {
                                try {
                                    XpCompat.callMethod(task, "onTaskStart");
                                    XpCompat.callMethod(task, "onWait");
                                    XpCompat.callMethod(task, "onTaskFinish");
                                } catch (Throwable t) {
                                    HookEntry.logError("Failed lifecycle shim for " + taskId, t);
                                }
                                HookEntry.log("[Startup] Skipped task: " + taskId);
                                param.setResult(null);
                            }
                        }
                    });
        } else {
            HookEntry.log("[Startup] NtStartupDispatcher or NtTask not found");
        }

        if (cfg.blockAdsAndTrackers) {
            Class<?> rmonitorStep = XpCompat.findClassIfExists("com.tencent.mobileqq.startup.step.InitQQRMonitorSDK", cl);
            if (rmonitorStep != null) {
                XpCompat.hookAllMethods(rmonitorStep, "doStep", XpCompat.MethodReplacement.returnConstant(Boolean.TRUE));
            }
        }
    }
}
