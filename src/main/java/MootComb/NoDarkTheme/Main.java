package MootComb.NoDarkTheme;

import android.os.Build;
import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

// Forces BatterySaverPolicy.Policy.enableNightMode = false in system_server
public class Main extends XposedModule {

    private static final boolean DEBUG = true;
    private static final String TAG = "NoDarkTheme";

    // Target class in system_server
    private static final String POLICY_CLASS =
        "com.android.server.power.batterysaver.BatterySaverPolicy$Policy";
    // Field that must always be false
    private static final String FIELD_NAME = "enableNightMode";

    private volatile boolean hooked = false;

    private static void logI(String msg) {
        if (DEBUG) Log.i(TAG, msg);
    }

    private static void logW(String msg) {
        if (DEBUG) Log.w(TAG, msg);
    }

    private static void logE(String msg) {
        if (DEBUG) Log.e(TAG, msg);
    }

    private static void logE(String msg, Throwable t) {
        if (DEBUG) Log.e(TAG, msg, t);
    }

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        logI("onModuleLoaded: process=" + param.getProcessName());
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        String pkg = param.getPackageName();
        logI("onPackageReady: pkg=" + pkg);
        if (!"android".equals(pkg)) return;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return;
        if (hooked) return;

        ClassLoader cl = param.getClassLoader();
        if (cl == null) {
            logE("classLoader is null");
            return;
        }

        try {
            Class<?> policyClass = cl.loadClass(POLICY_CLASS);
            logI("Policy class loaded: " + policyClass.getName());

            Field field = findField(policyClass);
            if (field == null) {
                logE("Field " + FIELD_NAME + " not found in " + POLICY_CLASS);
                return;
            }
            field.setAccessible(true);
            logI("Field found: " + field.getName() + " type=" + field.getType());

            int count = hookConstructors(policyClass, field);
            hooked = true;
            logI("Hooked constructors: " + count);
        } catch (Throwable t) {
            logE("onPackageReady error: " + t, t);
        }
    }

    // Finds the field, including inherited ones
    private Field findField(Class<?> clazz) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                Field f = current.getDeclaredField(FIELD_NAME);
                return f;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    // Hooks all constructors of the target class
    private int hookConstructors(Class<?> policyClass, Field field) {
        int count = 0;
        for (Constructor<?> ctor : policyClass.getDeclaredConstructors()) {
            try {
                hook(ctor).intercept(chain -> {
                    Object result = chain.proceed();
                    forceFieldFalse(chain.getThisObject(), field);
                    return result;
                });
                count++;
            } catch (Throwable t) {
                logE("hook constructor error: " + ctor + " -> " + t, t);
            }
        }
        return count;
    }

    // Sets the field to false; logs the previous value
    private void forceFieldFalse(Object instance, Field field) {
        if (instance == null) return;
        try {
            Object prev = field.get(instance);
            if (Boolean.TRUE.equals(prev)) {
                field.setBoolean(instance, false);
                logI("enableNightMode forced false");
            }
        } catch (Throwable t) {
            logE("forceFieldFalse error: " + t, t);
        }
    }

    // Optional: also hook any setter method if the field is mutated later
    private void hookSetters(Class<?> policyClass, Field field) {
        for (Method m : policyClass.getDeclaredMethods()) {
            String name = m.getName().toLowerCase();
            if (!name.contains("night") && !name.contains("enable")) continue;
            if (m.getParameterCount() != 1) continue;
            if (m.getParameterTypes()[0] != boolean.class
                && m.getParameterTypes()[0] != Boolean.class) continue;
            try {
                hook(m).intercept(chain -> {
                    Object result = chain.proceed();
                    forceFieldFalse(chain.getThisObject(), field);
                    return result;
                });
                logI("Hooked setter: " + m.getName());
            } catch (Throwable t) {
                logE("hook setter error: " + m.getName() + " -> " + t, t);
            }
        }
    }
}
