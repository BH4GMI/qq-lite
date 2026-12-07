package com.seagull.qqlite;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

/**
 * Reflection and hooking compatibility layer backed purely by libxposed API 101.
 */
public final class XpCompat {
    private XpCompat() {}

    public static final class MethodParam {
        public Executable method;
        public Object thisObject;
        public Object[] args;
        private Object result;
        private Throwable throwable;
        boolean returnEarly;

        public Object getResult() {
            return result;
        }

        public void setResult(Object result) {
            this.result = result;
            this.throwable = null;
            this.returnEarly = true;
        }

        public Throwable getThrowable() {
            return throwable;
        }

        public boolean hasThrowable() {
            return throwable != null;
        }

        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
            this.result = null;
            this.returnEarly = true;
        }
    }

    public abstract static class MethodHook {
        protected void beforeHookedMethod(MethodParam param) throws Throwable {}
        protected void afterHookedMethod(MethodParam param) throws Throwable {}
    }

    public abstract static class MethodReplacement extends MethodHook {
        public static final MethodReplacement DO_NOTHING = new MethodReplacement() {
            @Override
            protected Object replaceHookedMethod(MethodParam param) {
                return null;
            }
        };

        public static MethodReplacement returnConstant(final Object result) {
            return new MethodReplacement() {
                @Override
                protected Object replaceHookedMethod(MethodParam param) {
                    return result;
                }
            };
        }

        @Override
        protected void beforeHookedMethod(MethodParam param) throws Throwable {
            try {
                param.setResult(replaceHookedMethod(param));
            } catch (Throwable t) {
                param.setThrowable(t);
            }
        }

        protected abstract Object replaceHookedMethod(MethodParam param) throws Throwable;
    }

    public static Class<?> findClass(String className, ClassLoader cl) {
        try {
            return Class.forName(className, false, cl != null ? cl : XpCompat.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            throw new RuntimeException("Class not found: " + className, e);
        }
    }

    public static Class<?> findClassIfExists(String className, ClassLoader cl) {
        try {
            return Class.forName(className, false, cl != null ? cl : XpCompat.class.getClassLoader());
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    public static Object hookMethod(Executable executable, final MethodHook callback) {
        XposedInterface module = HookEntry.getModule();
        if (module == null) {
            throw new IllegalStateException("XposedModule not attached");
        }
        return module.hook(executable).intercept(chain -> {
            MethodParam param = new MethodParam();
            param.method = chain.getExecutable();
            param.thisObject = chain.getThisObject();
            List<Object> argList = chain.getArgs();
            param.args = argList != null ? argList.toArray() : new Object[0];

            try {
                callback.beforeHookedMethod(param);
            } catch (Throwable t) {
                HookEntry.logError("beforeHookedMethod", t);
            }

            if (param.returnEarly) {
                if (param.getThrowable() != null) {
                    throw param.getThrowable();
                }
                return param.getResult();
            }

            try {
                Object res = chain.proceed(param.args);
                param.result = res;
            } catch (Throwable t) {
                param.throwable = t;
            }

            param.returnEarly = false;
            try {
                callback.afterHookedMethod(param);
            } catch (Throwable t) {
                HookEntry.logError("afterHookedMethod", t);
            }

            if (param.getThrowable() != null) {
                throw param.getThrowable();
            }
            return param.getResult();
        });
    }

    public static List<Object> hookAllMethods(Class<?> clazz, String methodName, MethodHook callback) {
        List<Object> unhooks = new ArrayList<>();
        if (clazz == null) return unhooks;
        for (Method m : clazz.getDeclaredMethods()) {
            if (m.getName().equals(methodName)) {
                m.setAccessible(true);
                unhooks.add(hookMethod(m, callback));
            }
        }
        return unhooks;
    }

    public static List<Object> hookAllConstructors(Class<?> clazz, MethodHook callback) {
        List<Object> unhooks = new ArrayList<>();
        if (clazz == null) return unhooks;
        for (Constructor<?> c : clazz.getDeclaredConstructors()) {
            c.setAccessible(true);
            unhooks.add(hookMethod(c, callback));
        }
        return unhooks;
    }

    public static Object findAndHookMethod(String className, ClassLoader cl, String methodName, Object... parameterTypesAndCallback) {
        return findAndHookMethod(findClass(className, cl), methodName, parameterTypesAndCallback);
    }

    public static Object findAndHookMethod(Class<?> clazz, String methodName, Object... parameterTypesAndCallback) {
        if (parameterTypesAndCallback == null || parameterTypesAndCallback.length == 0
                || !(parameterTypesAndCallback[parameterTypesAndCallback.length - 1] instanceof MethodHook)) {
            throw new IllegalArgumentException("no callback defined");
        }
        MethodHook callback = (MethodHook) parameterTypesAndCallback[parameterTypesAndCallback.length - 1];
        Class<?>[] paramTypes = resolveParamTypes(clazz.getClassLoader(), parameterTypesAndCallback, parameterTypesAndCallback.length - 1);
        Method m = findMethodExact(clazz, methodName, paramTypes);
        return hookMethod(m, callback);
    }

    private static Class<?>[] resolveParamTypes(ClassLoader cl, Object[] args, int count) {
        Class<?>[] types = new Class<?>[count];
        for (int i = 0; i < count; i++) {
            Object p = args[i];
            if (p instanceof Class<?>) {
                types[i] = (Class<?>) p;
            } else if (p instanceof String) {
                types[i] = findClass((String) p, cl);
            } else {
                throw new IllegalArgumentException("parameter type must be Class or String: " + p);
            }
        }
        return types;
    }

    private static Method findMethodExact(Class<?> clazz, String methodName, Class<?>... parameterTypes) {
        Class<?> c = clazz;
        while (c != null) {
            try {
                Method m = c.getDeclaredMethod(methodName, parameterTypes);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchMethodError(clazz.getName() + "#" + methodName + Arrays.toString(parameterTypes));
    }

    private static Field findField(Class<?> clazz, String fieldName) {
        Class<?> c = clazz;
        while (c != null) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldError(clazz.getName() + "#" + fieldName);
    }

    public static Object getObjectField(Object obj, String fieldName) {
        try {
            return findField(obj.getClass(), fieldName).get(obj);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    public static void setObjectField(Object obj, String fieldName, Object value) {
        try {
            findField(obj.getClass(), fieldName).set(obj, value);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    public static Object getStaticObjectField(Class<?> clazz, String fieldName) {
        try {
            return findField(clazz, fieldName).get(null);
        } catch (IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }

    public static Object callMethod(Object obj, String methodName, Object... args) {
        try {
            Method m = findBestMethod(obj.getClass(), methodName, args);
            return m.invoke(obj, args);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new RuntimeException(e);
        }
    }

    public static Object callStaticMethod(Class<?> clazz, String methodName, Object... args) {
        try {
            Method m = findBestMethod(clazz, methodName, args);
            return m.invoke(null, args);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new RuntimeException(e);
        }
    }

    public static Object newInstance(Class<?> clazz, Object... args) {
        try {
            for (Constructor<?> ctor : clazz.getDeclaredConstructors()) {
                if (matches(ctor.getParameterTypes(), args)) {
                    ctor.setAccessible(true);
                    return ctor.newInstance(args);
                }
            }
            throw new NoSuchMethodException(clazz.getName() + ".<init>");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static Method findBestMethod(Class<?> clazz, String methodName, Object[] args) {
        Class<?> c = clazz;
        while (c != null) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(methodName) && matches(m.getParameterTypes(), args)) {
                    m.setAccessible(true);
                    return m;
                }
            }
            c = c.getSuperclass();
        }
        throw new NoSuchMethodError(clazz.getName() + "#" + methodName);
    }

    private static boolean matches(Class<?>[] paramTypes, Object[] args) {
        int argc = args == null ? 0 : args.length;
        if (paramTypes.length != argc) return false;
        for (int i = 0; i < argc; i++) {
            Object arg = args[i];
            Class<?> pt = paramTypes[i];
            if (arg == null) {
                if (pt.isPrimitive()) return false;
            } else if (!wrapPrimitive(pt).isAssignableFrom(arg.getClass())) {
                return false;
            }
        }
        return true;
    }

    private static Class<?> wrapPrimitive(Class<?> c) {
        if (!c.isPrimitive()) return c;
        if (c == boolean.class) return Boolean.class;
        if (c == int.class) return Integer.class;
        if (c == long.class) return Long.class;
        if (c == double.class) return Double.class;
        if (c == float.class) return Float.class;
        if (c == byte.class) return Byte.class;
        if (c == short.class) return Short.class;
        if (c == char.class) return Character.class;
        return c;
    }

    public static void ensurePublicMethod(Method m) {
        if (!Modifier.isPublic(m.getModifiers())) {
            m.setAccessible(true);
        }
    }
}
