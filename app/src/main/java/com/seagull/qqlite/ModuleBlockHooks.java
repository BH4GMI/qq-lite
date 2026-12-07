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
        if (cfg.blockMiniProgram) {
            hookMiniProgramRemoval(cl);
        }
        if (cfg.blockHeavyModules) {
            hookHeavyBusinessModules(cl);
            hookDynamicTabToQZone(cl);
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

    private static void hookMiniProgramRemoval(ClassLoader cl) {
        // 1. 拦截小程序/小游戏/经典农场/脑洞秀/漫剧的 Activity 跳转
        XpCompat.hookAllMethods(Instrumentation.class, "execStartActivity", new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                Intent intent = findIntentArg(param.args);
                if (intent != null && intent.getComponent() != null) {
                    String clsName = intent.getComponent().getClassName();
                    if (isBlockedActivityTarget(clsName)) {
                        HookEntry.log("[Block] Blocked startActivity: " + clsName);
                        param.setResult(null);
                    }
                }
            }
        });

        // 2. 拦截 bindService / startService，禁止拉起 Ilink2Service 等小程序后台进程
        XpCompat.hookAllMethods(ContextWrapper.class, "bindService", new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                Intent intent = findIntentArg(param.args);
                if (isBlockedServiceIntent(intent)) {
                    HookEntry.log("[Service] Blocked bindService: " + intent.getComponent().getClassName());
                    param.setResult(Boolean.FALSE);
                }
            }
        });
        XpCompat.hookAllMethods(ContextWrapper.class, "startService", new XpCompat.MethodHook() {
            @Override
            protected void beforeHookedMethod(XpCompat.MethodParam param) {
                Intent intent = findIntentArg(param.args);
                if (isBlockedServiceIntent(intent)) {
                    HookEntry.log("[Service] Blocked startService: " + intent.getComponent().getClassName());
                    param.setResult(null);
                }
            }
        });

        // 3. 拦截小程序与农场入口处理器
        hookVoidClassMethods(cl, "com.tencent.mobileqq.mini.entry.MiniAppEntryHandler", "onReceive");
        hookVoidClassMethods(cl, "com.tencent.mobileqq.mini.push.MiniAppPushHandler", "onReceive");
        hookVoidClassMethods(cl, "com.tencent.qqmini.sdk.launcher.AppLoaderFactory", "init");

        // 4. 彻底移除消息列表下拉二楼“小程序”抽屉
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

    private static boolean isBlockedActivityTarget(String clsName) {
        if (clsName == null) return false;
        return clsName.startsWith("com.tencent.mobileqq.mini.")
                || clsName.startsWith("com.tencent.mobileqq.minigame.")
                || clsName.startsWith("com.tencent.qqmini.")
                || clsName.startsWith("com.tencent.mm.plugin.appbrand.")
                || clsName.startsWith("com.tencent.luggage.")
                || clsName.startsWith("com.tencent.biz.comic.")
                || clsName.startsWith("com.tencent.mobileqq.zplan.aigc.")
                || clsName.startsWith("com.tencent.mobileqq.wink.aiavatar.")
                || clsName.startsWith("com.tencent.mobileqq.wink.aitaskbox.")
                || clsName.startsWith("com.tencent.mobileqq.ai.main.AIAvatar");
    }

    private static boolean isBlockedServiceIntent(Intent intent) {
        if (intent == null || intent.getComponent() == null) return false;
        String cls = intent.getComponent().getClassName();
        return cls.startsWith("com.tencent.luggage.")
                || cls.startsWith("com.tencent.mobileqq.mini.")
                || cls.startsWith("com.tencent.mobileqq.minigame.")
                || cls.startsWith("com.tencent.qqmini.")
                || cls.startsWith("com.tencent.mm.plugin.appbrand.");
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
                        CharSequence desc = v.getContentDescription();
                        if (desc != null && ("会员中心".contentEquals(desc) || "个性装扮".contentEquals(desc))) {
                            v.setTag(TAG_HIDE_VIEW, Boolean.TRUE);
                            param.args[0] = android.view.View.GONE;
                        }
                    }
                });

        // 2. 会员中心 / 个性装扮行容器通过 contentDescription 精准隐藏
        XpCompat.findAndHookMethod(android.view.View.class, "setContentDescription", CharSequence.class,
                new XpCompat.MethodHook() {
                    @Override
                    protected void afterHookedMethod(XpCompat.MethodParam param) {
                        CharSequence desc = (CharSequence) param.args[0];
                        if (desc != null && ("会员中心".contentEquals(desc) || "个性装扮".contentEquals(desc))) {
                            markAndHide((android.view.View) param.thisObject);
                        }
                    }
                });

        // 3. 创建QQ秀 & 底部天气城市（resource-id: pno）
        XpCompat.findAndHookMethod(android.widget.TextView.class, "setText",
                CharSequence.class, android.widget.TextView.BufferType.class,
                new XpCompat.MethodHook() {
                    @Override
                    protected void afterHookedMethod(XpCompat.MethodParam param) {
                        android.widget.TextView tv = (android.widget.TextView) param.thisObject;
                        CharSequence text = (CharSequence) param.args[0];
                        if (text != null && "创建QQ秀".contentEquals(text)) {
                            android.view.ViewParent p = tv.getParent();
                            if (p instanceof android.view.View) {
                                markAndHide((android.view.View) p);
                            } else {
                                markAndHide(tv);
                            }
                            return;
                        }
                        int id = tv.getId();
                        if (id != android.view.View.NO_ID) {
                            try {
                                String entryName = tv.getResources().getResourceEntryName(id);
                                if ("pno".equals(entryName)) {
                                    android.view.ViewParent p = tv.getParent();
                                    if (p instanceof android.view.View) {
                                        markAndHide((android.view.View) p);
                                    } else {
                                        markAndHide(tv);
                                    }
                                }
                            } catch (Throwable ignored) {}
                        }
                    }
                });
    }

    private static void markAndHide(android.view.View v) {
        if (v == null) return;
        v.setTag(TAG_HIDE_VIEW, Boolean.TRUE);
        if (v.getVisibility() != android.view.View.GONE) {
            v.setVisibility(android.view.View.GONE);
        }
    }
}
