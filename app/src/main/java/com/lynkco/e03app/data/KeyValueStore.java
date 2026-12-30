package com.lynkco.e03app.data;

/**
 * 纯 Java 键值存储抽象：Android 侧由 SharedPreferences 实现，L2 使用内存实现。
 * 所有写入通过 {@link Editor} 批量提交，便于原子应用与回滚。
 */
public interface KeyValueStore {
    boolean contains(String key);

    boolean getBoolean(String key, boolean defaultValue);

    int getInt(String key, int defaultValue);

    float getFloat(String key, float defaultValue);

    String getString(String key, String defaultValue);

    Editor edit();

    /** 批量编辑；commit 返回 false 或抛异常时调用方负责回滚。 */
    interface Editor {
        Editor putBoolean(String key, boolean value);

        Editor putInt(String key, int value);

        Editor putFloat(String key, float value);

        Editor putString(String key, String value);

        Editor remove(String key);

        boolean commit();
    }
}
