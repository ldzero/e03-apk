package com.lynkco.e03app.car;

import com.lynkco.e03app.util.Clock;

/** L2 可控时钟，测试中直接推进毫秒。 */
final class TestClock implements Clock {
    long now;

    TestClock(long now) {
        this.now = now;
    }

    @Override
    public long now() {
        return now;
    }
}
