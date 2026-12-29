package io.github.novicek000.shizutethering.access;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.os.IBinder;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Entry point for app_process, run as shell (Shizuku) or root. Those identities hold
 * TETHER_PRIVILEGED, which an ordinary app can never get, so they may use the same system API
 * as the Settings app. The same goes for notification channels. The last line printed is always {@code RESULT <code>}; 0 means success.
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
            switch (args[0]) {
                case "start":
                    result = start(tetheringManager());
                    break;
                case "stop":
                    result = stop(tetheringManager());
                    break;
                case "block-channel":
                    result = blockChannel(
                            args[1], Integer.parseInt(args[2]), args[3], args[4]);
                    break;
                default:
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

    private static IBinder service(String name) throws ReflectiveOperationException {
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class)
                .invoke(null, name);
        if (binder == null) throw new IllegalStateException("No service " + name);
        return binder;
    }

    /**
     * Does what switching the channel off in the system settings does. Shell may write channels
     * but not read them, so this writes the channel anew; everything else in it is default.
     */
    private static int blockChannel(String packageName, int uid, String id, String name)
            throws ReflectiveOperationException {
        NotificationChannel channel =
                new NotificationChannel(id, name, NotificationManager.IMPORTANCE_NONE);
        // Android overrules a channel that was off before it carried a foreground service.
        // The mark that it did carry one was renamed in a later version.
        for (Method method : NotificationChannel.class.getMethods()) {
            if (method.getName().equals("setFgServiceShown")
                    || method.getName().equals("setUserVisibleTaskShown")) {
                method.invoke(channel, true);
            }
        }
        Object manager = Class.forName("android.app.INotificationManager$Stub")
                .getMethod("asInterface", IBinder.class)
                .invoke(null, service("notification"));
        Class.forName("android.app.INotificationManager")
                .getMethod("updateNotificationChannelForPackage",
                        String.class, int.class, NotificationChannel.class)
                .invoke(manager, packageName, uid, channel);
        return 0;
    }

    private static Object tetheringManager() throws ReflectiveOperationException {
        IBinder binder = service("tethering");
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
