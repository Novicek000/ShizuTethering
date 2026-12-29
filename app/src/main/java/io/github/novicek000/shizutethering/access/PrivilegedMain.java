package io.github.novicek000.shizutethering.access;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.IBinder;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Entry point for app_process, run as shell (Shizuku) or root. Those identities hold
 * TETHER_PRIVILEGED, which an ordinary app can never get, so they may use the same system API
 * as the Settings app. The last line printed is always {@code RESULT <code>}; 0 means success.
 */
@SuppressLint({"PrivateApi", "BlockedPrivateApi", "DiscouragedPrivateApi"})
public final class PrivilegedMain {
    public static final String RESULT_PREFIX = "RESULT ";

    private static final int TETHERING_USB = 1;
    private static final int RESULT_TIMEOUT = -1;
    private static final int RESULT_EXCEPTION = -2;
    private static final long START_TIMEOUT_SECONDS = 15;

    private PrivilegedMain() {
    }

    public static void main(String[] args) {
        int result;
        try {
            Object manager = tetheringManager();
            if ("start".equals(args[0])) {
                result = start(manager);
            } else if ("stop".equals(args[0])) {
                result = stop(manager);
            } else {
                throw new IllegalArgumentException("Unknown command " + args[0]);
            }
        } catch (Throwable e) {
            Throwable cause = e instanceof InvocationTargetException && e.getCause() != null
                    ? e.getCause() : e;
            System.out.println(cause);
            result = RESULT_EXCEPTION;
        }
        System.out.println(RESULT_PREFIX + result);
        System.out.flush();
        // Binder threads would otherwise keep the process alive.
        System.exit(result == 0 ? 0 : 1);
    }

    private static Object tetheringManager() throws ReflectiveOperationException {
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class)
                .invoke(null, "tethering");
        if (binder == null) throw new IllegalStateException("Tethering service not found");
        Supplier<IBinder> supplier = () -> binder;
        return Class.forName("android.net.TetheringManager")
                .getConstructor(Context.class, Supplier.class)
                .newInstance(new ShellContext(), supplier);
    }

    private static int start(Object manager) throws ReflectiveOperationException,
            InterruptedException {
        Class<?> callbackClass =
                Class.forName("android.net.TetheringManager$StartTetheringCallback");
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger result = new AtomicInteger(RESULT_TIMEOUT);
        Object callback = Proxy.newProxyInstance(callbackClass.getClassLoader(),
                new Class<?>[]{callbackClass}, (proxy, method, methodArgs) -> {
                    switch (method.getName()) {
                        case "onTetheringStarted":
                            result.set(0);
                            done.countDown();
                            return null;
                        case "onTetheringFailed":
                            result.set((Integer) methodArgs[0]);
                            done.countDown();
                            return null;
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == methodArgs[0];
                        case "toString":
                            return "StartTetheringCallback";
                        default:
                            return null;
                    }
                });
        Executor direct = Runnable::run;
        manager.getClass()
                .getMethod("startTethering", int.class, Executor.class, callbackClass)
                .invoke(manager, TETHERING_USB, direct, callback);
        done.await(START_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        return result.get();
    }

    private static int stop(Object manager) throws ReflectiveOperationException {
        manager.getClass().getMethod("stopTethering", int.class).invoke(manager, TETHERING_USB);
        return 0;
    }

    /** All TetheringManager wants from a context is the name of the calling package. */
    private static final class ShellContext extends ContextWrapper {
        ShellContext() {
            super(null);
        }

        @Override
        public String getPackageName() {
            return "com.android.shell";
        }

        // Hidden in older SDKs, so no @Override.
        public String getOpPackageName() {
            return "com.android.shell";
        }

        @Override
        public String getAttributionTag() {
            return null;
        }
    }
}
