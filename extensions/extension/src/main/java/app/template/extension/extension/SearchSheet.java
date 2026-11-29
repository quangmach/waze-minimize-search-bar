package app.template.extension.extension;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.Window;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public final class SearchSheet {
    private static final Handler HANDLER = new Handler(Looper.getMainLooper());
    private static WeakReference<Object> collector = new WeakReference<>(null);
    private static final long TIMEOUT_MS = 10000;
    private static boolean down;
    private static boolean startupPending;
    private static boolean startupScheduled;
    private static int startupAttempts;
    private static final Runnable STARTUP_COLLAPSE = new Runnable() {
        @Override public void run() {
            if (!startupPending || down) return;
            Object item = collector.get();
            if (item != null) {
                try {
                    Object state = sheet(item);
                    Object current = state.getClass().getMethod("i").invoke(state);
                    if (current instanceof Enum) {
                        String name = ((Enum<?>) current).name();
                        if ("PartiallyExpanded".equals(name) || "Expanded".equals(name)) emit(item);
                    }
                } catch (Throwable e) { Log.w("WazeSearchPatch", "Startup collapse failed", e); }
            }
            if (++startupAttempts < 8) HANDLER.postDelayed(this, 500);
            else startupPending = false;
        }
    };
    private static final Runnable AUTO_HIDE = () -> {
        Object item = collector.get();
        if (item == null || down) return;
        try {
            Object state = sheet(item);
            Object settled = state.getClass().getMethod("h").invoke(state);
            if (!(settled instanceof Enum) || "Hidden".equals(((Enum<?>) settled).name())) return;
            emit(item);
        } catch (Throwable e) { Log.w("WazeSearchPatch", "Auto-hide failed", e); }
    };

    private static void emit(Object item) throws Exception {
        Method emit = null;
        for (Method m : item.getClass().getDeclaredMethods())
            if (m.getName().equals("emit") && m.getParameterCount() == 2) { emit = m; break; }
        if (emit == null) throw new NoSuchMethodException("emit");
        emit.setAccessible(true);
        emit.invoke(item, null, null);
    }

    private static Object field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }
    private static Object sheet(Object item) throws Exception {
        Object screen = field(item, "a");
        Object holder = screen.getClass().getMethod("a").invoke(screen);
        return holder.getClass().getMethod("c").invoke(holder);
    }
    private static void schedule() {
        HANDLER.removeCallbacks(AUTO_HIDE);
        if (!down && collector.get() != null) HANDLER.postDelayed(AUTO_HIDE, TIMEOUT_MS);
    }
    public static void register(Object item) {
        try {
            Object id;
            try { id = field(item, "$cid"); } catch (NoSuchFieldException ignored) { id = field(item, "c"); }
            if (((Integer) id) != 1) return;
            collector = new WeakReference<>(item);
            if (startupPending && !startupScheduled) {
                startupScheduled = true;
                HANDLER.postDelayed(STARTUP_COLLAPSE, 500);
            }
            schedule();
        } catch (Throwable e) { Log.w("WazeSearchPatch", "Registration failed", e); }
    }
    public static Object toggle(Object holder, Object continuation) throws Throwable {
        try {
            Object state = holder.getClass().getMethod("c").invoke(holder);
            Object current = state.getClass().getMethod("i").invoke(state);
            boolean hidden = current instanceof Enum && "Hidden".equals(((Enum<?>) current).name());
            Method transition = null;
            for (Method m : state.getClass().getMethods())
                if (m.getName().equals(hidden ? "o" : "m") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(continuation)) { transition = m; break; }
            if (transition == null) throw new NoSuchMethodException("sheet transition");
            Object result = transition.invoke(state, continuation);
            schedule();
            return result;
        } catch (InvocationTargetException e) { throw e.getCause(); }
    }
    public static void install(Activity activity) {
        try {
            HANDLER.removeCallbacks(STARTUP_COLLAPSE);
            startupPending = true;
            startupScheduled = false;
            startupAttempts = 0;
            if (collector.get() != null) {
                startupScheduled = true;
                HANDLER.postDelayed(STARTUP_COLLAPSE, 500);
            }
            Window window = activity.getWindow();
            Window.Callback original = window.getCallback();
            if (original == null || Proxy.isProxyClass(original.getClass())) return;
            Window.Callback wrapped = (Window.Callback) Proxy.newProxyInstance(
                Window.Callback.class.getClassLoader(), new Class<?>[]{Window.Callback.class}, (proxy, method, args) -> {
                    if ("dispatchTouchEvent".equals(method.getName()) && args != null && args[0] instanceof MotionEvent) {
                        int action = ((MotionEvent) args[0]).getActionMasked();
                        if (action == MotionEvent.ACTION_DOWN) { down = true; startupPending = false; HANDLER.removeCallbacks(STARTUP_COLLAPSE); HANDLER.removeCallbacks(AUTO_HIDE); }
                        else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) { down = false; schedule(); }
                    }
                    try { return method.invoke(original, args); }
                    catch (InvocationTargetException e) { throw e.getCause(); }
                });
            window.setCallback(wrapped);
        } catch (Throwable e) { Log.w("WazeSearchPatch", "Touch monitoring unavailable", e); }
    }
}
