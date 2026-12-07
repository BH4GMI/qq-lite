package com.seagull.qqlite;

import android.app.Instrumentation;
import android.content.ContextWrapper;
import android.content.Intent;

/**
 * 彻底删除/禁用重型业务模块与广告SDK：
 * 1. 小程序 / 小游戏 / QQ经典农场 (WXA / MiniApp / MiniGame / MetaFarm / Ilink2Service)
 * 2. 频道 (Guild) / 小世界 (QCircle) / 超级QQ秀与装扮 (ZPlan) / 脑洞秀 (AIGC/AIAvatar) / 漫剧 (Comic/Drama)
 * 3. 广告 SDK (GDT / Tangram) / QNE / OPR 端侧推理
 * 4. 底部“动态”Tab (LEBA) 直接替换为按需加载的空间动态 (QZONE)，不点不加载
 */
public final class ModuleBlockHooks {
    private ModuleBlockHooks() {}

    public static void install(ClassLoader cl, final OptConfig cfg) {
        // 拦截所有非核心业务的 Activity 跳转与 Service 拉起（小程序/农场/漫剧/脑洞秀/ZPlan/UE4/Zootopia）
        if (cfg.blockMiniProgram || cfg.blockHeavyModules) {
            hookEntryAndServiceBlocker(cfg);
        }
        if (cfg.blockMiniProgram) {
            hookMiniProgramRemoval(cl);
        }
        if (cfg.blockHeavyModules) {
            hookHeavyBusinessModules(cl);
        }
        if (cfg.lazyDynamicQzoneTab) {
            hookDynamicTabToQZone(cl);
        }
        if (cfg.cleanDrawerUi) {
            hookDrawerCleanup();
        }
        if (cfg.blockAdsAndTrackers) {
            hookAdsAndEdgeAI(cl);
        }
    }

    private static void hookDynamicTabToQZone(ClassLoader cl) {
        Class<?> creatorCls = XpCompat.findClassIfExists("com.tencent.mobileqq.activity.home.impl.TabFrameCreatorImpl", cl);
        Class<?> frameFragCls = XpCompat.findClassIfExists("com.tencent.mobileqq.app.FrameFragment", cl);
        if (creatorCls != null && frameFragCls != null) {
            XpCompat.findAndHookMethod(creatorCls, "buildFrameByKey", String.class, frameFragCls,
                    new XpCompat.MethodHook() {
                        @Override
                        protected void beforeHookedMethod(XpCompat.MethodParam param) {
                            if ("LEBA".equals(param.args[0])) {
                                param.args[0] = "QZONE";
                                HookEntry.log("[Tab] Redirected LEBA tab to lazy-loaded QZONE");
                            }
                        }
                    });
        }
    }

    private static void hookEntryAndServiceBlocker(final OptConfig cfg) {
        XpCompat.hookAllMethods(Instrumentation.class, "execStartActivity", new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                Intent intent = findIntentArg(param.args);
                if (intent != null && intent.getComponent() != null) {
                    String clsName = intent.getComponent().getClassName();
                    if ((cfg.blockMiniProgram && isMiniBlockedTarget(clsName))
                            || (cfg.blockHeavyModules && isHeavyBlockedTarget(clsName))) {
                        HookEntry.log("[Block] Blocked startActivity: " + clsName);
                        param.setResult(null);
                    }
                }
            }
        });

        XpCompat.hookAllMethods(ContextWrapper.class, "bindService", new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                Intent intent = findIntentArg(param.args);
                if (isBlockedServiceIntent(intent, cfg)) {
                    HookEntry.log("[Service] Blocked bindService: " + intent.getComponent().getClassName());
                    param.setResult(Boolean.FALSE);
                }
            }
        });
        XpCompat.hookAllMethods(ContextWrapper.class, "startService", new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                Intent intent = findIntentArg(param.args);
                if (isBlockedServiceIntent(intent, cfg)) {
                    HookEntry.log("[Service] Blocked startService: " + intent.getComponent().getClassName());
                    param.setResult(null);
                }
            }
        });
    }

    private static void hookMiniProgramRemoval(ClassLoader cl) {
        // 拦截小程序与农场入口处理器
        hookVoidClassMethods(cl, "com.tencent.mobileqq.mini.entry.MiniAppEntryHandler", "onReceive");
        hookVoidClassMethods(cl, "com.tencent.mobileqq.mini.push.MiniAppPushHandler", "onReceive");
        hookVoidClassMethods(cl, "com.tencent.qqmini.sdk.launcher.AppLoaderFactory", "init");

        // 彻底移除消息列表下拉二楼“小程序”抽屉
        hookMiniAppPullDesktop(cl);
    }

    private static void hookMiniAppPullDesktop(ClassLoader cl) {
        String hostName = "com.tencent.mobileqq.mini.entry.expDesktop.part.MiniAppExpDesktopPartHost";
        hookVoidClassMethods(cl, hostName, "initLater");
        hookVoidClassMethods(cl, hostName, "initPartHostUI");
        hookVoidClassMethods(cl, hostName, "miniAppDesktopOpen");
        hookVoidClassMethods(cl, hostName, "onDesktopOpened");
        hookVoidClassMethods(cl, hostName, "onHeaderShowProgress");

        Class<?> refreshPartCls = XpCompat.findClassIfExists(
                "com.tencent.mobileqq.activity.home.chats.biz.MiniAppRefreshPart", cl);
        if (refreshPartCls != null) {
            XpCompat.hookAllMethods(refreshPartCls, "onInitView", new XpCompat.MethodHook() {
                @Override
                protected void afterHookedMethod(XpCompat.MethodParam param) {
                    try {
                        Object header = XpCompat.getObjectField(param.thisObject, "o");
                        if (header != null) {
                            // 将二楼触发比例拉高到不可触发，保留普通下拉刷新
                            XpCompat.callMethod(header, "l", 999.0f);
                            Object twoLevelLayout = XpCompat.callMethod(header, "s");
                            if (twoLevelLayout instanceof android.view.View) {
                                ((android.view.View) twoLevelLayout).setVisibility(android.view.View.GONE);
                            }
                            HookEntry.log("[Mini] Disabled MiniApp two-level pull desktop");
                        }
                    } catch (Throwable t) {
                        HookEntry.logError("Failed to disable MiniAppRefreshPart two-level", t);
                    }
                }
            });
        }
    }

    private static void hookHeavyBusinessModules(ClassLoader cl) {
        // 小世界 (QCircle)
        hookVoidClassMethods(cl, "com.tencent.biz.qcircleshadow.handler.QCircleHandler", "onReceive");
        hookVoidClassMethods(cl, "com.tencent.mobileqq.qcircle.api.impl.QCircleClassApiImpl", "initDelegate");

        // 超级QQ秀 / ZPlan / 脑洞秀 (AIGC)
        hookVoidClassMethods(cl, "com.tencent.mobileqq.zplan.api.impl.ZPlanNTPushApiImpl", "registerNTPush");
        hookVoidClassMethods(cl, "com.tencent.mobileqq.avatar.api.impl.QQZplanOutsideAvatarApiImpl", "init");
        hookVoidClassMethods(cl, "com.tencent.mobileqq.zplan.aigc.impl.ZPlanAIGCHelperImpl", "init");

        // 漫剧 / 动漫
        hookVoidClassMethods(cl, "com.tencent.mobileqq.emosm.vipcomic.VipComicMqqHandler", "onReceive");
        hookVoidClassMethods(cl, "com.tencent.mobileqq.activity.recent.bannerprocessor.ComicBannerProcessor", "updateBanner");

        // 频道 (Guild) 后台焦点/预加载服务
        hookVoidClassMethods(cl, "com.tencent.guild.api.impl.LocalFocusServiceImpl", "onCreate");
    }

    private static void hookAdsAndEdgeAI(ClassLoader cl) {
        Class<?> oprLoader = XpCompat.findClassIfExists("com.tencent.mobileqq.opr.utils.SoLoader", cl);
        if (oprLoader != null) {
            XpCompat.hookAllMethods(oprLoader, "load", XpCompat.MethodReplacement.DO_NOTHING);
        }
        Class<?> qneLoader = XpCompat.findClassIfExists("com.tencent.qne.util.SoLoader", cl);
        if (qneLoader != null) {
            XpCompat.hookAllMethods(qneLoader, "load", XpCompat.MethodReplacement.DO_NOTHING);
        }

        hookVoidClassMethods(cl, "com.qq.e.comm.managers.GDTAdSdk", "init");
        hookVoidClassMethods(cl, "com.qq.e.comm.managers.GDTAdSdk", "initWithoutStart");
        hookVoidClassMethods(cl, "com.tencent.gdtad.aditem.GdtAdLoader", "load");
        hookVoidClassMethods(cl, "com.tencent.ams.mosaic.MosaicManager", "init");
    }

    private static boolean isMiniBlockedTarget(String clsName) {
        if (clsName == null) return false;
        return clsName.startsWith("com.tencent.mobileqq.mini.")
                || clsName.startsWith("com.tencent.mobileqq.minigame.")
                || clsName.startsWith("com.tencent.qqmini.")
                || clsName.startsWith("com.tencent.mm.plugin.appbrand.")
                || clsName.startsWith("com.tencent.luggage.");
    }

    private static boolean isHeavyBlockedTarget(String clsName) {
        if (clsName == null) return false;
        return clsName.startsWith("com.tencent.biz.comic.")
                || clsName.startsWith("com.tencent.mobileqq.zplan.")
                || clsName.startsWith("com.tencent.mobileqq.zootopia.")
                || clsName.startsWith("com.tencent.zplan.")
                || clsName.startsWith("com.epicgames.ue4.")
                || clsName.startsWith("com.tencent.filament.")
                || clsName.startsWith("com.tencent.mobileqq.qqshow.")
                || clsName.startsWith("com.tencent.mobileqq.wink.aiavatar.")
                || clsName.startsWith("com.tencent.mobileqq.wink.aitaskbox.")
                || clsName.startsWith("com.tencent.mobileqq.ai.main.AIAvatar");
    }

    private static boolean isBlockedServiceIntent(Intent intent, OptConfig cfg) {
        if (intent == null || intent.getComponent() == null) return false;
        String cls = intent.getComponent().getClassName();
        if (cfg.blockMiniProgram && isMiniBlockedTarget(cls)) {
            return true;
        }
        return cfg.blockHeavyModules && (cls.startsWith("com.tencent.zplan.")
                || cls.startsWith("com.tencent.mobileqq.zplan.")
                || cls.startsWith("com.tencent.mobileqq.zootopia.")
                || cls.startsWith("com.epicgames.ue4."));
    }

    private static Intent findIntentArg(Object[] args) {
        if (args == null) return null;
        for (Object arg : args) {
            if (arg instanceof Intent) {
                return (Intent) arg;
            }
        }
        return null;
    }

    private static void hookVoidClassMethods(ClassLoader cl, String className, String methodName) {
        Class<?> cls = XpCompat.findClassIfExists(className, cl);
        if (cls != null) {
            XpCompat.hookAllMethods(cls, methodName, XpCompat.MethodReplacement.DO_NOTHING);
        }
    }

    private static final int TAG_HIDE_VIEW = 0x7A0F9901;

    private static void hookDrawerCleanup() {
        // 1. 拦截 setVisibility，防止隐藏后又被业务代码重新置为 VISIBLE
        XpCompat.findAndHookMethod(android.view.View.class, "setVisibility", int.class,
                new XpCompat.MethodHook() {
                    @Override
                    protected void beforeHookedMethod(XpCompat.MethodParam param) {
                        android.view.View v = (android.view.View) param.thisObject;
                        if (Boolean.TRUE.equals(v.getTag(TAG_HIDE_VIEW))) {
                            param.args[0] = android.view.View.GONE;
                            return;
                        }
                        if (isDrawerBlockedDesc(v.getContentDescription())) {
                            v.setTag(TAG_HIDE_VIEW, Boolean.TRUE);
                            param.args[0] = android.view.View.GONE;
                        }
                    }
                });

        // 2. 兜底：XML inflate 出来的 Button/TextView 上屏时直接检查 contentDescription 与 text
        XpCompat.findAndHookMethod(android.view.View.class, "onAttachedToWindow",
                new XpCompat.MethodHook() {
                    @Override
                    protected void afterHookedMethod(XpCompat.MethodParam param) {
                        android.view.View v = (android.view.View) param.thisObject;
                        if (isDrawerBlockedDesc(v.getContentDescription())) {
                            markAndHide(v);
                            return;
                        }
                        if (v instanceof android.widget.TextView) {
                            handleDrawerTextView((android.widget.TextView) v, ((android.widget.TextView) v).getText());
                        }
                    }
                });

        // 3. 动态 setContentDescription 拦截
        XpCompat.findAndHookMethod(android.view.View.class, "setContentDescription", CharSequence.class,
                new XpCompat.MethodHook() {
                    @Override
                    protected void afterHookedMethod(XpCompat.MethodParam param) {
                        if (isDrawerBlockedDesc((CharSequence) param.args[0])) {
                            markAndHide((android.view.View) param.thisObject);
                        }
                    }
                });

        // 4. 动态 setText 拦截：会员中心 / 个性装扮 / 免流量 / 创建QQ秀 / 天气(pno)
        XpCompat.findAndHookMethod(android.widget.TextView.class, "setText",
                CharSequence.class, android.widget.TextView.BufferType.class,
                new XpCompat.MethodHook() {
                    @Override
                    protected void afterHookedMethod(XpCompat.MethodParam param) {
                        handleDrawerTextView((android.widget.TextView) param.thisObject, (CharSequence) param.args[0]);
                    }
                });
    }

    private static boolean isDrawerBlockedDesc(CharSequence desc) {
        if (desc == null) return false;
        String s = desc.toString().trim();
        return "会员中心".equals(s) || "个性装扮".equals(s) || "免流量".equals(s);
    }

    private static void handleDrawerTextView(android.widget.TextView tv, CharSequence text) {
        if (text != null) {
            String s = text.toString().trim();
            if ("创建QQ秀".equals(s)) {
                android.view.ViewParent p = tv.getParent();
                markAndHide(p instanceof android.view.View ? (android.view.View) p : tv);
                return;
            }
            if ("会员中心".equals(s) || "个性装扮".equals(s) || "免流量".equals(s)) {
                // pll(TextView) -> plk(LinearLayout) -> Button(行容器)
                android.view.View target = tv;
                android.view.ViewParent p1 = tv.getParent();
                if (p1 instanceof android.view.View) {
                    target = (android.view.View) p1;
                    android.view.ViewParent p2 = p1.getParent();
                    if (p2 instanceof android.widget.Button || p2 instanceof android.view.ViewGroup) {
                        // 仅当 p1 是 plk 且 p2 是行容器时隐藏 p2
                        try {
                            int pid = target.getId();
                            if (pid != android.view.View.NO_ID && "plk".equals(tv.getResources().getResourceEntryName(pid))) {
                                target = (android.view.View) p2;
                            }
                        } catch (Throwable ignored) {}
                    }
                }
                markAndHide(target);
                return;
            }
        }
        int id = tv.getId();
        if (id != android.view.View.NO_ID) {
            try {
                if ("pno".equals(tv.getResources().getResourceEntryName(id))) {
                    android.view.ViewParent p = tv.getParent();
                    markAndHide(p instanceof android.view.View ? (android.view.View) p : tv);
                }
            } catch (Throwable ignored) {}
        }
    }

    private static void markAndHide(android.view.View v) {
        if (v == null) return;
        v.setTag(TAG_HIDE_VIEW, Boolean.TRUE);
        if (v.getVisibility() != android.view.View.GONE) {
            v.setVisibility(android.view.View.GONE);
        }
    }
}
