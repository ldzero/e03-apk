package com.lynkco.e03app.data;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** L2 内存键值存储：可模拟类型不符、读取异常、提交失败/抛异常。 */
public final class FakeKeyValueStore implements KeyValueStore {
    public final Map<String, Object> values = new LinkedHashMap<String, Object>();
    public int commitCount;
    public boolean failNextCommit;
    public boolean throwOnCommit;
    public boolean throwOnGet;
    public String throwKey;

    @Override
    public boolean contains(String key) {
        checkRead(key);
        return values.containsKey(key);
    }

    @Override
    public boolean getBoolean(String key, boolean defaultValue) {
        checkRead(key);
        Object value = values.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Boolean)) {
            throw new ClassCastException(key);
        }
        return ((Boolean) value).booleanValue();
    }

    @Override
    public int getInt(String key, int defaultValue) {
        checkRead(key);
        Object value = values.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Integer)) {
            throw new ClassCastException(key);
        }
        return ((Integer) value).intValue();
    }

    @Override
    public float getFloat(String key, float defaultValue) {
        checkRead(key);
        Object value = values.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof Float)) {
            throw new ClassCastException(key);
        }
        return ((Float) value).floatValue();
    }

    @Override
    public String getString(String key, String defaultValue) {
        checkRead(key);
        Object value = values.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (!(value instanceof String)) {
            throw new ClassCastException(key);
        }
        return (String) value;
    }

    @Override
    public Editor edit() {
        return new FakeEditor();
    }

    public Object raw(String key) {
        return values.get(key);
    }

    public void putRaw(String key, Object value) {
        values.put(key, value);
    }

    private void checkRead(String key) {
        if (throwOnGet || (throwKey != null && throwKey.equals(key))) {
            throw new IllegalStateException("模拟读取失败: " + key);
        }
    }

    private final class FakeEditor implements Editor {
        private final Map<String, Object> pending = new LinkedHashMap<String, Object>();
        private final Set<String> removals = new HashSet<String>();

        @Override
        public Editor putBoolean(String key, boolean value) {
            pending.put(key, Boolean.valueOf(value));
            removals.remove(key);
            return this;
        }

        @Override
        public Editor putInt(String key, int value) {
            pending.put(key, Integer.valueOf(value));
            removals.remove(key);
            return this;
        }

        @Override
        public Editor putFloat(String key, float value) {
            pending.put(key, Float.valueOf(value));
            removals.remove(key);
            return this;
        }

        @Override
        public Editor putString(String key, String value) {
            pending.put(key, value);
            removals.remove(key);
            return this;
        }

        @Override
        public Editor remove(String key) {
            removals.add(key);
            pending.remove(key);
            return this;
        }

        @Override
        public boolean commit() {
            if (throwOnCommit) {
                throw new IllegalStateException("模拟提交异常");
            }
            if (failNextCommit) {
                failNextCommit = false;
                return false;
            }
            for (String key : removals) {
                values.remove(key);
            }
            for (Map.Entry<String, Object> entry : pending.entrySet()) {
                if (entry.getValue() == null) {
                    values.remove(entry.getKey());
                } else {
                    values.put(entry.getKey(), entry.getValue());
                }
            }
            commitCount++;
            return true;
        }
    }
}
