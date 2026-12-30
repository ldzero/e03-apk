package com.lynkco.e03app.data;

import android.content.Context;
import android.content.SharedPreferences;

/** Android SharedPreferences 实现的 KeyValueStore（应用私有文件 e03_prefs）。 */
public class SharedPrefsStore implements KeyValueStore {
    private static final String PREF_NAME = "e03_prefs";

    private final SharedPreferences prefs;

    public SharedPrefsStore(Context context) {
        this.prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    @Override
    public boolean contains(String key) {
        return prefs.contains(key);
    }

    @Override
    public boolean getBoolean(String key, boolean defaultValue) {
        return prefs.getBoolean(key, defaultValue);
    }

    @Override
    public int getInt(String key, int defaultValue) {
        return prefs.getInt(key, defaultValue);
    }

    @Override
    public float getFloat(String key, float defaultValue) {
        return prefs.getFloat(key, defaultValue);
    }

    @Override
    public String getString(String key, String defaultValue) {
        return prefs.getString(key, defaultValue);
    }

    @Override
    public Editor edit() {
        return new PrefsEditor(prefs.edit());
    }

    private static final class PrefsEditor implements Editor {
        private final SharedPreferences.Editor editor;

        PrefsEditor(SharedPreferences.Editor editor) {
            this.editor = editor;
        }

        @Override
        public Editor putBoolean(String key, boolean value) {
            editor.putBoolean(key, value);
            return this;
        }

        @Override
        public Editor putInt(String key, int value) {
            editor.putInt(key, value);
            return this;
        }

        @Override
        public Editor putFloat(String key, float value) {
            editor.putFloat(key, value);
            return this;
        }

        @Override
        public Editor putString(String key, String value) {
            editor.putString(key, value);
            return this;
        }

        @Override
        public Editor remove(String key) {
            editor.remove(key);
            return this;
        }

        @Override
        public boolean commit() {
            return editor.commit();
        }
    }
}
