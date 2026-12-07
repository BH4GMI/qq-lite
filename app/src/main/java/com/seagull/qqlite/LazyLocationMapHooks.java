package com.seagull.qqlite;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.os.Bundle;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 1. 地图与定位引擎 (txmapengine / tencentloc / tencentlocsapp) 按需懒加载：
 *    冷启动与后台期间拦截 SO 加载和静默定位请求；仅当用户主动打开地图/位置相关界面时放行。
 * 2. 仅 Hook Runtime.loadLibrary0 / load0（不可 Hook @CallerSensitive 的 System.loadLibrary，
 *    否则会破坏 Reflection.getCallerClass() 导致 linker namespace 错误）。
 * 3. 只拦截 Java 层已同步屏蔽或确定安全的重型业务 SO，避免调用 native 方法触发 UnsatisfiedLinkError。
 */
public final class LazyLocationMapHooks {
    private LazyLocationMapHooks() {}

    private static volatile boolean sLocationMapAllowed = false;
    private static volatile boolean sMediaAllowed = false;

    private static final Set<String> MINI_LIBS = new HashSet<>(Arrays.asList(
            "wxa-runtime-binding", "wxaopenruntimejni", "appbrandcommon",
            "mmv8", "mmj2v8", "magicbrush", "mmbox2d", "mmphysx",
            "mmskia", "mmwebrtc", "wmpfcommonjni", "luggage-zlib-ng", "108168wxa",
            "ilink2", "ilink_network", "ilink_tdi", "ilink_protobuf", "ilink_xlog", "ilink_dev"
    ));

    private static final Set<String> HEAVY_MODULE_LIBS = new HashSet<>(Arrays.asList(
            "zplan_interface_dynamic", "zplan_service"
    ));

    private static final Set<String> TRACKER_AI_LIBS = new HashSet<>(Arrays.asList(
            "qqneuroedge", "opr", "opencv"
    ));

    private static final Set<String> LAZY_LOCATION_MAP_LIBS = new HashSet<>(Arrays.asList(
            "txmapengine", "tencentloc", "tencentlocsapp"
    ));

    public static void install(ClassLoader cl, String proc, final OptConfig cfg) {
        if (cfg.lazyLoadLocationMap) {
            installLocationMapGate(cl);
        }
        installSoLoaderFilter(cfg);
    }

    private static void installLocationMapGate(ClassLoader cl) {
        XpCompat.hookAllMethods(Instrumentation.class, "execStartActivity", new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                if (param.args == null) return;
                for (Object arg : param.args) {
                    if (arg instanceof Intent) {
                        Intent intent = (Intent) arg;
                        if (intent.getComponent() != null) {
                            String clsName = intent.getComponent().getClassName();
                            if (isLocationMapUi(clsName) && !sLocationMapAllowed) {
                                sLocationMapAllowed = true;
                                HookEntry.log("[LazyLocMap] Allowed via Intent: " + clsName);
                            } else if (isMediaVideoUi(clsName) && !sMediaAllowed) {
                                sMediaAllowed = true;
                                HookEntry.log("[LazyMedia] Allowed via Intent: " + clsName);
                            }
                        }
                    }
                }
            }
        });

        XpCompat.findAndHookMethod(Activity.class, "onCreate", Bundle.class, new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                if (param.thisObject == null) return;
                String clsName = param.thisObject.getClass().getName();
                if (isLocationMapUi(clsName)) {
                    if (!sLocationMapAllowed) {
                        sLocationMapAllowed = true;
                        HookEntry.log("[LazyLocMap] Allowed via Activity: " + clsName);
                    }
                } else if (isMediaVideoUi(clsName)) {
                    if (!sMediaAllowed) {
                        sMediaAllowed = true;
                        HookEntry.log("[LazyMedia] Allowed via Activity: " + clsName);
                    }
                }
            }
        });

        String[] locManagers = {
                "com.tencent.map.geolocation.TencentLocationManager",
                "com.tencent.map.geolocation.sapp.TencentLocationManager"
        };
        for (String clsName : locManagers) {
            Class<?> cls = XpCompat.findClassIfExists(clsName, cl);
            if (cls != null) {
                XpCompat.hookAllMethods(cls, "requestLocationUpdates", new XpCompat.MethodHook() {
                    @Override
                    protected void beforeHookedMethod(XpCompat.MethodParam param) {
                        if (!sLocationMapAllowed && !isCallStackLocationMap()) {
                            HookEntry.log("[LazyLocMap] Blocked background requestLocationUpdates");
                            param.setResult(0);
                        }
                    }
                });
            }
        }
    }

    private static void installSoLoaderFilter(final OptConfig cfg) {
        XpCompat.MethodHook libNameHook = new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                String libName = extractStringArg(param.args);
                if (shouldBlockSo(libName, cfg)) {
                    HookEntry.log("[SO] Blocked loadLibrary0: " + libName);
                    param.setResult(null);
                }
            }
        };

        XpCompat.MethodHook libPathHook = new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                String path = extractStringArg(param.args);
                String libName = extractLibNameFromPath(path);
                if (shouldBlockSo(libName, cfg)) {
                    HookEntry.log("[SO] Blocked load0: " + path);
                    param.setResult(null);
                }
            }
        };

        XpCompat.hookAllMethods(Runtime.class, "loadLibrary0", libNameHook);
        XpCompat.hookAllMethods(Runtime.class, "load0", libPathHook);
    }

    private static boolean shouldBlockSo(String libName, OptConfig cfg) {
        if (libName == null || libName.isEmpty()) {
            return false;
        }
        if (cfg.lazyLoadLocationMap && LAZY_LOCATION_MAP_LIBS.contains(libName)) {
            if (sLocationMapAllowed || isCallStackLocationMap()) {
                sLocationMapAllowed = true;
                return false;
            }
            return true;
        }
        if (cfg.lazyLoadLocationMap && libName.startsWith("DownloadProxy")) {
            return !sMediaAllowed;
        }
        if (cfg.blockMiniProgram && MINI_LIBS.contains(libName)) {
            return true;
        }
        if (cfg.blockHeavyModules && HEAVY_MODULE_LIBS.contains(libName)) {
            return true;
        }
        return cfg.blockAdsAndTrackers && TRACKER_AI_LIBS.contains(libName);
    }

    private static boolean isLocationMapUi(String clsName) {
        if (clsName == null) return false;
        String lower = clsName.toLowerCase();
        if (lower.contains("qcircle") || lower.contains("gdt") || lower.contains("zplan")) {
            return false;
        }
        return lower.contains("location") || lower.contains("qqmap")
                || lower.contains("mapactivity") || lower.contains("poimap");
    }

    private static boolean isMediaVideoUi(String clsName) {
        if (clsName == null) return false;
        String lower = clsName.toLowerCase();
        return lower.contains("video") || lower.contains("shortvideo")
                || lower.contains("qzone") || lower.contains("mediapicker")
                || lower.contains("gallery");
    }

    private static boolean isCallStackLocationMap() {
        StackTraceElement[] trace = Thread.currentThread().getStackTrace();
        for (int i = 0; i < Math.min(trace.length, 24); i++) {
            String cn = trace[i].getClassName();
            if (isLocationMapUi(cn) || cn.contains("com.tencent.mobileqq.location.")) {
                return true;
            }
        }
        return false;
    }

    private static String extractStringArg(Object[] args) {
        if (args == null) return null;
        for (Object arg : args) {
            if (arg instanceof String) {
                return (String) arg;
            }
        }
        return null;
    }

    private static String extractLibNameFromPath(String path) {
        if (path == null) return null;
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        if (name.startsWith("lib") && name.endsWith(".so") && name.length() > 6) {
            return name.substring(3, name.length() - 3);
        }
        return name;
    }
}
