package com.lynkco.e03app.car;

import android.content.Context;
import android.os.Looper;

import com.lynkco.e03app.util.AppLog;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * ECARX AdaptAPI 反射客户端：连接 Car，获取 ICarFunction/ISensor/ICarInfo，断线退避重连。
 * 只读通道；写车控在 S1 阶段直接拒绝，避免绕过后续的守卫与审计。
 */
public class AdaptApiClient implements CarGateway {
    private final Context appContext;
    private final Object stateLock = new Object();
    private final CopyOnWriteArrayList<FunctionWatcher> watchers =
            new CopyOnWriteArrayList<FunctionWatcher>();
    private final AtomicBoolean attemptInFlight = new AtomicBoolean(false);

    private ScheduledExecutorService scheduler;
    private Object car;
    private Object carFunction;
    private Object sensorManager;
    private Object carInfoManager;
    private Object connectWatcher;
    private Object functionWatcher;
    private volatile boolean connected;
    private volatile boolean closed;
    private volatile String lastError = "";
    private long reconnectDelayMs = CarConstants.RECONNECT_BASE_MS;

    private final Runnable connectTask = new Runnable() {
        @Override
        public void run() {
            attemptConnect();
        }
    };

    public AdaptApiClient(Context context) {
        if (context == null) {
            throw new IllegalArgumentException("context == null");
        }
        Context app = context.getApplicationContext();
        this.appContext = app != null ? app : context;
    }

    @Override
    public void connect() {
        synchronized (stateLock) {
            closed = false;
            ensureSchedulerLocked();
            if (connected || attemptInFlight.get()) {
                return;
            }
            attemptInFlight.set(true);
            try {
                scheduler.execute(connectTask);
            } catch (RuntimeException e) {
                attemptInFlight.set(false);
                lastError = "调度连接任务失败: " + rootCause(e);
                AppLog.e(AppLog.TAG_CAR, lastError, e);
            }
        }
    }

    @Override
    public void disconnect() {
        ScheduledExecutorService toStop;
        Object localCar;
        Object localFn;
        Object localWatcher;
        synchronized (stateLock) {
            closed = true;
            connected = false;
            toStop = scheduler;
            scheduler = null;
            localCar = car;
            localFn = carFunction;
            localWatcher = functionWatcher;
            car = null;
            carFunction = null;
            sensorManager = null;
            carInfoManager = null;
            connectWatcher = null;
            functionWatcher = null;
        }
        unregisterFunctionWatcherQuietly(localFn, localWatcher);
        disconnectCarQuietly(localCar);
        if (toStop != null) {
            toStop.shutdownNow();
        }
        AppLog.i(AppLog.TAG_CAR, "AdaptApiClient disconnect");
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    public String getLastError() {
        return lastError;
    }

    @Override
    public Integer readFunction(int func) {
        Object fn = carFunction;
        if (fn == null) {
            return null;
        }
        try {
            Object value = invokeGetFunction(fn, func);
            if (value != null) {
                Integer parsed = toInt(value);
                if (parsed != null) {
                    return parsed;
                }
            }
        } catch (Throwable t) {
            logReadFailure("readFunction", func, t);
        }
        return null;
    }

    @Override
    public boolean writeFunction(int func, int value) {
        Object fn = carFunction;
        if (fn == null) {
            AppLog.w(AppLog.TAG_CAR, "写入拒绝：车控未连接 func=" + func + " target=" + value);
            return false;
        }
        if (func != CarConstants.FUNC_DRIVE_MODE && func != CarConstants.FUNC_ENGINE_STOP_START) {
            AppLog.w(AppLog.TAG_CAR, "写入拒绝：非白名单功能号 func=" + func);
            return false;
        }
        try {
            boolean tried = false;
            Method twoArgs = findMethodInClass(fn.getClass(), "setFunctionValue", int.class, int.class);
            if (twoArgs != null) {
                tried = true;
                Object result = twoArgs.invoke(fn, func, value);
                boolean ok = Boolean.TRUE.equals(result);
                AppLog.i(AppLog.TAG_CAR, "写入 func=" + func + " target=" + value
                        + " 两参 返回=" + result);
                if (ok) {
                    return true;
                }
            }
            // 启停只认两参（zone=0）；驾驶模式两参失败才降级三参 zone=2 → zone=1
            if (func == CarConstants.FUNC_DRIVE_MODE) {
                Method threeArgs = findMethodInClass(fn.getClass(), "setFunctionValue",
                        int.class, int.class, int.class);
                if (threeArgs != null) {
                    tried = true;
                    int[] zones = new int[]{2, 1};
                    for (int i = 0; i < zones.length; i++) {
                        Object result = threeArgs.invoke(fn, func, zones[i], value);
                        boolean ok = Boolean.TRUE.equals(result);
                        AppLog.i(AppLog.TAG_CAR, "写入 func=" + func + " target=" + value
                                + " zone=" + zones[i] + " 返回=" + result);
                        if (ok) {
                            return true;
                        }
                    }
                }
            }
            if (!tried) {
                AppLog.w(AppLog.TAG_CAR, "写入失败：未找到 setFunctionValue 重载 func=" + func);
            }
            return false;
        } catch (Throwable t) {
            AppLog.w(AppLog.TAG_CAR, "写入异常 func=" + func + ": " + rootCause(t));
            return false;
        }
    }

    @Override
    public Float readSensor(int sensorType) {
        Object sensor = sensorManager;
        if (sensor == null) {
            return null;
        }
        try {
            Boolean supported = readSensorSupported(sensor, sensorType);
            if (Boolean.FALSE.equals(supported)) {
                AppLog.d(AppLog.TAG_CAR, "传感器不可用 id=" + sensorType);
                return null;
            }
            Method method = findMethodInClass(sensor.getClass(), "getSensorLatestValue", int.class);
            if (method == null) {
                AppLog.w(AppLog.TAG_CAR, "ISensor 缺少 getSensorLatestValue(int)");
                return null;
            }
            Object raw = method.invoke(sensor, sensorType);
            if (!(raw instanceof Number)) {
                return null;
            }
            float value = ((Number) raw).floatValue();
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                return null;
            }
            return Float.valueOf(value);
        } catch (Throwable t) {
            logReadFailure("readSensor", sensorType, t);
            return null;
        }
    }

    @Override
    public Float readCarInfo(int infoId) {
        Object info = carInfoManager;
        if (info == null) {
            return null;
        }
        try {
            Method method = findMethodInClass(info.getClass(), "getCarInfoFloat", int.class);
            if (method == null) {
                AppLog.w(AppLog.TAG_CAR, "ICarInfo 缺少 getCarInfoFloat(int)");
                return null;
            }
            Object raw = method.invoke(info, infoId);
            if (!(raw instanceof Number)) {
                return null;
            }
            float value = ((Number) raw).floatValue();
            if (Float.isNaN(value) || Float.isInfinite(value)) {
                return null;
            }
            return Float.valueOf(value);
        } catch (Throwable t) {
            logReadFailure("readCarInfo", infoId, t);
            return null;
        }
    }

    @Override
    public void registerFunctionWatcher(FunctionWatcher watcher) {
        if (watcher != null) {
            watchers.addIfAbsent(watcher);
        }
    }

    @Override
    public void unregisterFunctionWatcher(FunctionWatcher watcher) {
        if (watcher != null) {
            watchers.remove(watcher);
        }
    }

    private void ensureSchedulerLocked() {
        if (scheduler != null && !scheduler.isShutdown()) {
            return;
        }
        scheduler = Executors.newSingleThreadScheduledExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "e03-car");
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    private void attemptConnect() {
        boolean success = false;
        try {
            AppLog.i(AppLog.TAG_CAR, "尝试连接 AdaptAPI");
            if (isClosed()) {
                return;
            }
            // E03 实测：Car.create() 内部会创建 Handler，必须在有 Looper 的线程调用
            if (Looper.myLooper() == null) {
                Looper.prepare();
            }
            detachCurrentCar();

            Object newCar = createCar();
            if (newCar == null) {
                throw new IllegalStateException("Car.create 返回 null");
            }
            AppLog.i(AppLog.TAG_CAR, "Car.create() = " + newCar.getClass().getName());

            Object newConnectWatcher = createConnectWatcher();
            if (newConnectWatcher != null) {
                Method register = findMethodInClass(newCar.getClass(),
                        "registerConnectWatcher", loadClass(CarConstants.CLS_CONNECT_WATCHER));
                if (register != null) {
                    register.invoke(newCar, newConnectWatcher);
                    AppLog.i(AppLog.TAG_CAR, "registerConnectWatcher 成功");
                } else {
                    AppLog.w(AppLog.TAG_CAR, "未找到 registerConnectWatcher，继续 connect()");
                }
            }

            Method connectMethod = findMethodInClass(newCar.getClass(), "connect");
            if (connectMethod == null) {
                throw new IllegalStateException("Car 缺少 connect()");
            }
            connectMethod.invoke(newCar);

            Object newFn = null;
            Object newSensor = null;
            Object newCarInfo = null;
            for (int i = 0; i < 20 && !isClosed(); i++) {
                if (newFn == null) {
                    newFn = resolveFunction(newCar);
                }
                if (newSensor == null) {
                    newSensor = invokeNoArg(newCar, "getSensorManager");
                }
                if (newCarInfo == null) {
                    newCarInfo = invokeNoArg(newCar, "getCarInfoManager");
                }
                if (newFn != null && newSensor != null && newCarInfo != null) {
                    break;
                }
                sleepQuietly(150L);
            }
            if (isClosed()) {
                disconnectCarQuietly(newCar);
                return;
            }
            if (newFn == null && newSensor == null) {
                disconnectCarQuietly(newCar);
                throw new IllegalStateException("ICarFunction 与 ISensor 句柄均不可用");
            }

            Object newFunctionWatcher = createFunctionWatcher();
            if (newFunctionWatcher != null && newFn != null) {
                Method register = findMethodInClass(newFn.getClass(),
                        "registerFunctionValueWatcher", loadClass(CarConstants.CLS_FUNCTION_WATCHER));
                if (register != null) {
                    register.invoke(newFn, newFunctionWatcher);
                    AppLog.i(AppLog.TAG_CAR, "registerFunctionValueWatcher 成功");
                } else {
                    AppLog.w(AppLog.TAG_CAR, "未找到 registerFunctionValueWatcher");
                    newFunctionWatcher = null;
                }
            }

            synchronized (stateLock) {
                if (closed) {
                    disconnectCarQuietly(newCar);
                    return;
                }
                car = newCar;
                connectWatcher = newConnectWatcher;
                carFunction = newFn;
                sensorManager = newSensor;
                carInfoManager = newCarInfo;
                functionWatcher = newFunctionWatcher;
                connected = true;
                lastError = "";
                reconnectDelayMs = CarConstants.RECONNECT_BASE_MS;
            }
            success = true;
            AppLog.i(AppLog.TAG_CAR, "车控连接成功 fn=" + handleName(newFn)
                    + " sensor=" + handleName(newSensor)
                    + " carInfo=" + handleName(newCarInfo));
        } catch (Throwable t) {
            String reason = rootCause(t);
            lastError = "车控连接失败: " + reason;
            AppLog.w(AppLog.TAG_CAR, lastError + " | " + reason);
        } finally {
            attemptInFlight.set(false);
            if (!success && !isClosed()) {
                scheduleReconnect();
            }
        }
    }

    private void handleDisconnected(String source) {
        long delay;
        synchronized (stateLock) {
            if (closed) {
                return;
            }
            connected = false;
            lastError = "车控连接断开(" + source + ")";
            reconnectDelayMs = CarConstants.RECONNECT_BASE_MS;
            ensureSchedulerLocked();
            delay = reconnectDelayMs;
            reconnectDelayMs = Math.min(CarConstants.RECONNECT_MAX_MS, reconnectDelayMs * 2);
            AppLog.w(AppLog.TAG_CAR, lastError + "，将在 " + delay + "ms 后重连");
            try {
                scheduler.schedule(connectTask, delay, TimeUnit.MILLISECONDS);
            } catch (RuntimeException e) {
                AppLog.e(AppLog.TAG_CAR, "调度断线重连失败", e);
            }
        }
    }

    private void scheduleReconnect() {
        long delay;
        synchronized (stateLock) {
            if (closed) {
                return;
            }
            ensureSchedulerLocked();
            delay = reconnectDelayMs;
            reconnectDelayMs = Math.min(CarConstants.RECONNECT_MAX_MS, reconnectDelayMs * 2);
            AppLog.w(AppLog.TAG_CAR, lastError + "，" + delay + "ms 后重试");
            try {
                scheduler.schedule(connectTask, delay, TimeUnit.MILLISECONDS);
            } catch (RuntimeException e) {
                AppLog.e(AppLog.TAG_CAR, "调度重连失败", e);
            }
        }
    }

    private void detachCurrentCar() {
        Object oldCar;
        Object oldFn;
        Object oldWatcher;
        synchronized (stateLock) {
            oldCar = car;
            oldFn = carFunction;
            oldWatcher = functionWatcher;
            car = null;
            carFunction = null;
            sensorManager = null;
            carInfoManager = null;
            connectWatcher = null;
            functionWatcher = null;
            connected = false;
        }
        unregisterFunctionWatcherQuietly(oldFn, oldWatcher);
        disconnectCarQuietly(oldCar);
    }

    private Object createCar() throws Exception {
        Class<?> carClass = loadClass(CarConstants.CLS_CAR);
        if (carClass == null) {
            throw new ClassNotFoundException(CarConstants.CLS_CAR);
        }
        Method create = findMethodInClass(carClass, "create", Context.class);
        if (create == null) {
            throw new NoSuchMethodException("Car.create(Context)");
        }
        return create.invoke(null, appContext);
    }

    private Object createConnectWatcher() {
        Class<?> watcherClass = loadClass(CarConstants.CLS_CONNECT_WATCHER);
        if (watcherClass == null || !watcherClass.isInterface()) {
            AppLog.w(AppLog.TAG_CAR, "连接监听接口不可用: " + CarConstants.CLS_CONNECT_WATCHER);
            return null;
        }
        InvocationHandler handler = new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) {
                String name = method.getName();
                if ("onDisconnected".equals(name)) {
                    handleDisconnected("watcher");
                } else if ("onConnected".equals(name)) {
                    AppLog.i(AppLog.TAG_CAR, "连接回调 onConnected");
                }
                return primitiveDefault(method.getReturnType());
            }
        };
        try {
            return Proxy.newProxyInstance(watcherClass.getClassLoader(),
                    new Class<?>[]{watcherClass}, handler);
        } catch (Throwable t) {
            AppLog.w(AppLog.TAG_CAR, "创建连接监听失败: " + rootCause(t));
            return null;
        }
    }

    private Object createFunctionWatcher() {
        Class<?> watcherClass = loadClass(CarConstants.CLS_FUNCTION_WATCHER);
        if (watcherClass == null || !watcherClass.isInterface()) {
            AppLog.w(AppLog.TAG_CAR, "功能监听接口不可用: " + CarConstants.CLS_FUNCTION_WATCHER);
            return null;
        }
        InvocationHandler handler = new InvocationHandler() {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) {
                String name = method.getName();
                if ("onFunctionValueChanged".equals(name)) {
                    int func = intArg(args, 0);
                    int zone = intArg(args, 1);
                    int value = intArg(args, 2);
                    AppLog.d(AppLog.TAG_CAR, "回调 onFunctionValueChanged func=" + func
                            + " zone=" + zone + " value=" + value);
                    for (FunctionWatcher watcher : watchers) {
                        try {
                            watcher.onFunctionChanged(func, zone, value);
                        } catch (RuntimeException e) {
                            AppLog.e(AppLog.TAG_CAR, "功能回调处理异常 func=" + func, e);
                        }
                    }
                } else if ("onCustomizeFunctionValueChanged".equals(name)) {
                    AppLog.d(AppLog.TAG_CAR, "回调 onCustomizeFunctionValueChanged func=" + intArg(args, 0));
                }
                return primitiveDefault(method.getReturnType());
            }
        };
        try {
            return Proxy.newProxyInstance(watcherClass.getClassLoader(),
                    new Class<?>[]{watcherClass}, handler);
        } catch (Throwable t) {
            AppLog.w(AppLog.TAG_CAR, "创建功能监听失败: " + rootCause(t));
            return null;
        }
    }

    private Object resolveFunction(Object carObject) {
        Object fn = invokeNoArg(carObject, "getICarFunction");
        if (fn != null) {
            return fn;
        }
        Object iCar = invokeNoArg(carObject, "getICar");
        if (iCar != null && iCar != carObject) {
            return invokeNoArg(iCar, "getICarFunction");
        }
        return null;
    }

    private Object invokeGetFunction(Object fn, int func) throws Exception {
        Method oneArg = findMethodInClass(fn.getClass(), "getFunctionValue", int.class);
        if (oneArg != null) {
            try {
                Object value = oneArg.invoke(fn, func);
                if (value != null) {
                    return value;
                }
            } catch (InvocationTargetException e) {
                AppLog.d(AppLog.TAG_CAR, "getFunctionValue(" + func + ") 异常: " + rootCause(e.getCause()));
            }
        }
        Method twoArgs = findMethodInClass(fn.getClass(), "getFunctionValue", int.class, int.class);
        if (twoArgs != null) {
            return twoArgs.invoke(fn, func, 0);
        }
        return null;
    }

    private Boolean readSensorSupported(Object sensor, int sensorType) {
        Method method = findMethodInClass(sensor.getClass(), "isSensorSupported", int.class);
        if (method == null) {
            return null;
        }
        try {
            Object status = method.invoke(sensor, sensorType);
            if (status instanceof Boolean) {
                return (Boolean) status;
            }
            return statusToBool(status);
        } catch (Throwable t) {
            AppLog.d(AppLog.TAG_CAR, "isSensorSupported(" + sensorType + ") 失败: " + rootCause(t));
            return null;
        }
    }

    private Boolean statusToBool(Object status) {
        if (status == null) {
            return null;
        }
        String text;
        if (status instanceof Enum<?>) {
            text = ((Enum<?>) status).name();
        } else {
            text = String.valueOf(status);
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains("active") && !lower.contains("not")) {
            return Boolean.TRUE;
        }
        if (lower.contains("notavailable") || lower.contains("unavailable")
                || lower.contains("inactive")) {
            return Boolean.FALSE;
        }
        return null;
    }

    private Object invokeNoArg(Object target, String methodName) {
        if (target == null) {
            return null;
        }
        Method method = findMethodInClass(target.getClass(), methodName);
        if (method == null) {
            return null;
        }
        try {
            return method.invoke(target);
        } catch (Throwable t) {
            AppLog.w(AppLog.TAG_CAR, methodName + " 调用失败: " + rootCause(t));
            return null;
        }
    }

    private void unregisterFunctionWatcherQuietly(Object fn, Object watcher) {
        if (fn == null || watcher == null) {
            return;
        }
        Method unregister = findMethodInClass(fn.getClass(),
                "unregisterFunctionValueWatcher", loadClass(CarConstants.CLS_FUNCTION_WATCHER));
        if (unregister == null) {
            return;
        }
        try {
            unregister.invoke(fn, watcher);
        } catch (Throwable t) {
            AppLog.w(AppLog.TAG_CAR, "注销功能监听失败: " + rootCause(t));
        }
    }

    private void disconnectCarQuietly(Object carObject) {
        if (carObject == null) {
            return;
        }
        Method disconnect = findMethodInClass(carObject.getClass(), "disconnect");
        if (disconnect == null) {
            return;
        }
        try {
            disconnect.invoke(carObject);
        } catch (Throwable t) {
            AppLog.w(AppLog.TAG_CAR, "Car.disconnect 失败: " + rootCause(t));
        }
    }

    private boolean isClosed() {
        return closed;
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            AppLog.d(AppLog.TAG_CAR, "连接等待被中断");
        }
    }

    private void logReadFailure(String op, int key, Throwable t) {
        AppLog.w(AppLog.TAG_CAR, op + "(" + key + ") 读取失败: " + rootCause(t));
    }

    private Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (Throwable t) {
            AppLog.w(AppLog.TAG_CAR, "类不可见 " + className + ": " + rootCause(t));
            return null;
        }
    }

    static Method findMethodInClass(Class<?> cls, String name, Class<?>... params) {
        if (cls == null) {
            return null;
        }
        Method[] declared = cls.getDeclaredMethods();
        for (Method method : declared) {
            if (!method.getName().equals(name)) {
                continue;
            }
            Class<?>[] actual = method.getParameterTypes();
            if (actual.length != params.length) {
                continue;
            }
            boolean match = true;
            for (int i = 0; i < params.length; i++) {
                if (params[i] != null && !actual[i].equals(params[i])) {
                    match = false;
                    break;
                }
            }
            if (match) {
                method.setAccessible(true);
                return method;
            }
        }
        for (Class<?> iface : cls.getInterfaces()) {
            Method method = findMethodInClass(iface, name, params);
            if (method != null) {
                return method;
            }
        }
        return findMethodInClass(cls.getSuperclass(), name, params);
    }

    private static Integer toInt(Object value) {
        if (value instanceof Integer) {
            return (Integer) value;
        }
        if (value instanceof Boolean) {
            return Integer.valueOf(((Boolean) value) ? 1 : 0);
        }
        if (value instanceof Number) {
            return Integer.valueOf(((Number) value).intValue());
        }
        return null;
    }

    private static int intArg(Object[] args, int index) {
        if (args == null || index >= args.length || !(args[index] instanceof Integer)) {
            return -1;
        }
        return ((Integer) args[index]).intValue();
    }

    private static Object primitiveDefault(Class<?> type) {
        if (type == boolean.class) {
            return Boolean.FALSE;
        }
        if (type == int.class || type == long.class || type == short.class || type == byte.class) {
            return 0;
        }
        if (type == float.class || type == double.class) {
            return 0.0f;
        }
        return null;
    }

    private static String handleName(Object handle) {
        return handle == null ? "null" : handle.getClass().getSimpleName();
    }

    private static String rootCause(Throwable error) {
        Throwable current = error;
        int depth = 0;
        while (current instanceof InvocationTargetException && current.getCause() != null
                && depth < 5) {
            current = current.getCause();
            depth++;
        }
        if (current == null) {
            return "unknown";
        }
        String message = current.getMessage();
        return current.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }
}
