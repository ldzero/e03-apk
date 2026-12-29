package com.lynkco.e03app.util;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** 单线程异步文件日志，单文件 5MB，超限轮转到 app.log.1。 */
public class FileLog {
    public static final long DEFAULT_MAX_BYTES = 5L * 1024L * 1024L;
    public static final String FILE_NAME = "app.log";
    public static final String ROTATED_NAME = "app.log.1";

    private final File dir;
    private final File currentFile;
    private final File rotatedFile;
    private final long maxBytes;
    private final Object lock = new Object();
    private final ExecutorService executor;
    private final AtomicReference<String> lastError = new AtomicReference<String>();
    private long currentSize;
    private OutputStream out;
    private volatile boolean closed;

    public FileLog(File dir) {
        this(dir, DEFAULT_MAX_BYTES);
    }

    public FileLog(File dir, long maxBytes) {
        if (dir == null) {
            throw new IllegalArgumentException("dir == null");
        }
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("maxBytes <= 0");
        }
        this.dir = dir;
        this.currentFile = new File(dir, FILE_NAME);
        this.rotatedFile = new File(dir, ROTATED_NAME);
        this.maxBytes = maxBytes;
        this.currentSize = currentFile.exists() ? currentFile.length() : 0L;
        this.executor = Executors.newSingleThreadExecutor(new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "e03-filelog");
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    public void write(final String line) {
        if (line == null || closed) {
            return;
        }
        final byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
        executor.execute(new Runnable() {
            @Override
            public void run() {
                synchronized (lock) {
                    if (closed) {
                        return;
                    }
                    try {
                        append(bytes);
                    } catch (IOException e) {
                        lastError.set(e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                }
            }
        });
    }

    private void append(byte[] bytes) throws IOException {
        ensureDir();
        if (out == null) {
            out = new FileOutputStream(currentFile, true);
        }
        if (currentSize > 0L && currentSize + bytes.length > maxBytes) {
            rotate();
            out = new FileOutputStream(currentFile, false);
        }
        out.write(bytes);
        out.flush();
        currentSize += bytes.length;
    }

    private void rotate() throws IOException {
        closeOut();
        if (rotatedFile.exists() && !rotatedFile.delete()) {
            throw new IOException("无法删除旧轮转文件: " + rotatedFile);
        }
        if (currentFile.exists() && !currentFile.renameTo(rotatedFile)) {
            throw new IOException("无法轮转日志: " + currentFile);
        }
        currentSize = 0L;
    }

    private void ensureDir() throws IOException {
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("无法创建日志目录: " + dir);
        }
    }

    private void closeOut() throws IOException {
        if (out != null) {
            out.close();
            out = null;
        }
    }

    /** 等待此前提交的写入全部落盘。 */
    public void flush() {
        if (closed) {
            return;
        }
        try {
            Future<?> future = executor.submit(new Runnable() {
                @Override
                public void run() {
                    synchronized (lock) {
                        try {
                            if (out != null) {
                                out.flush();
                            }
                        } catch (IOException e) {
                            lastError.set("flush " + e.getClass().getSimpleName() + ": " + e.getMessage());
                        }
                    }
                }
            });
            future.get(5L, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            lastError.set("flush InterruptedException");
        } catch (Exception e) {
            lastError.set("flush " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        executor.execute(new Runnable() {
            @Override
            public void run() {
                synchronized (lock) {
                    try {
                        closeOut();
                    } catch (IOException e) {
                        lastError.set("close " + e.getClass().getSimpleName() + ": " + e.getMessage());
                    }
                }
            }
        });
        executor.shutdown();
        try {
            executor.awaitTermination(5L, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            lastError.set("close InterruptedException");
        }
    }

    public File getCurrentFile() {
        return currentFile;
    }

    public File getRotatedFile() {
        return rotatedFile;
    }

    public long getMaxBytes() {
        return maxBytes;
    }

    public String getLastError() {
        return lastError.get();
    }
}
