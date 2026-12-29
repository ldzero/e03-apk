package com.lynkco.e03app.data;

/** 数据新鲜度判断；默认 120s 过期（SRS 第 264 行），不修改既有阈值。 */
public final class Freshness {
    public static final long DEFAULT_TTL_MS = 120000L;

    private Freshness() {
    }

    public static boolean hasData(long updatedAtMs) {
        return updatedAtMs > 0L;
    }

    public static boolean isStale(long updatedAtMs, long nowMs) {
        return isStale(updatedAtMs, nowMs, DEFAULT_TTL_MS);
    }

    /** 超过 ttlMs 才过期；恰好等于 ttlMs 仍视为新鲜；时钟回拨视为新鲜。 */
    public static boolean isStale(long updatedAtMs, long nowMs, long ttlMs) {
        if (!hasData(updatedAtMs) || ttlMs <= 0L) {
            return true;
        }
        long age = nowMs - updatedAtMs;
        if (age < 0L) {
            return false;
        }
        return age > ttlMs;
    }

    public static long ageMs(long updatedAtMs, long nowMs) {
        if (!hasData(updatedAtMs)) {
            return -1L;
        }
        long age = nowMs - updatedAtMs;
        return age < 0L ? 0L : age;
    }
}
