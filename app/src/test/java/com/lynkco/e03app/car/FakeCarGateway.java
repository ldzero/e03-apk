package com.lynkco.e03app.car;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** L2 假车控网关：可配置写入是否被接受、是否真正生效，并统计写入次数。 */
final class FakeCarGateway implements CarGateway {
    boolean connected = true;
    boolean writeAccepted = true;
    boolean writeTakesEffect = true;
    int writeCount;

    final Map<Integer, Integer> functions = new HashMap<Integer, Integer>();
    final Map<Integer, Float> sensors = new HashMap<Integer, Float>();
    final List<FunctionWatcher> watchers = new ArrayList<FunctionWatcher>();

    @Override
    public void connect() {
        connected = true;
    }

    @Override
    public void disconnect() {
        connected = false;
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    @Override
    public Integer readFunction(int func) {
        return functions.get(Integer.valueOf(func));
    }

    @Override
    public boolean writeFunction(int func, int value) {
        writeCount++;
        if (writeAccepted && writeTakesEffect) {
            functions.put(Integer.valueOf(func), Integer.valueOf(value));
        }
        return writeAccepted;
    }

    @Override
    public Float readSensor(int sensorType) {
        return sensors.get(Integer.valueOf(sensorType));
    }

    @Override
    public Float readCarInfo(int infoId) {
        return null;
    }

    @Override
    public void registerFunctionWatcher(FunctionWatcher watcher) {
        watchers.add(watcher);
    }

    @Override
    public void unregisterFunctionWatcher(FunctionWatcher watcher) {
        watchers.remove(watcher);
    }
}
