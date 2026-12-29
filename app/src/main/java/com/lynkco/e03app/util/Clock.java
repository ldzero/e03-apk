package com.lynkco.e03app.util;

/** 可注入时钟，便于 L2 测试与过期判断。 */
public interface Clock {
    long now();

    Clock SYSTEM = new Clock() {
        @Override
        public long now() {
            return System.currentTimeMillis();
        }
    };
}
