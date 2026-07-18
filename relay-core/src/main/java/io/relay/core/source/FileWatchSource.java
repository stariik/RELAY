package io.relay.core.source;

import io.relay.core.pipeline.NodeDef;
import io.relay.core.step.Cfg;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Watches a directory for new files (java.nio WatchService). A short settle loop
 * waits until the file's size stops changing before emitting, so half-copied files
 * never enter the pipeline. Idempotency key = name + size + mtime.
 */
public class FileWatchSource implements Source {

    private final Path dir;
    private final PathMatcher matcher;
    private final long settleMs;
    private volatile boolean running;
    private WatchService watchService;
    private Thread thread;

    public FileWatchSource(NodeDef def) {
        this.dir = Path.of(Cfg.req(def, "dir"));
        this.matcher = FileSystems.getDefault().getPathMatcher("glob:" + Cfg.str(def, "pattern", "*"));
        this.settleMs = Cfg.lng(def, "settleMs", 250);
    }

    @Override
    public void start(SourceListener listener) {
        running = true;
        thread = Thread.ofVirtual().name("relay-src-file:" + dir).start(() -> watchLoop(listener));
    }

    private void watchLoop(SourceListener listener) {
        try {
            Files.createDirectories(dir);
            watchService = dir.getFileSystem().newWatchService();
            dir.register(watchService, StandardWatchEventKinds.ENTRY_CREATE);
            while (running) {
                WatchKey key = watchService.poll(500, TimeUnit.MILLISECONDS);
                if (key == null) {
                    continue;
                }
                for (WatchEvent<?> ev : key.pollEvents()) {
                    if (ev.kind() != StandardWatchEventKinds.ENTRY_CREATE) {
                        continue;
                    }
                    Path file = dir.resolve((Path) ev.context());
                    if (matcher.matches(file.getFileName())) {
                        emitWhenSettled(file, listener);
                    }
                }
                key.reset();
            }
        } catch (InterruptedException | java.nio.file.ClosedWatchServiceException e) {
            // shutting down
        } catch (IOException e) {
            System.err.println("[relay] file watch failed on " + dir + ": " + e);
        }
    }

    private void emitWhenSettled(Path file, SourceListener listener) throws InterruptedException {
        try {
            long size = -1;
            for (int i = 0; i < 20; i++) {
                long s = Files.exists(file) ? Files.size(file) : -1;
                if (s >= 0 && s == size) {
                    break;
                }
                size = s;
                Thread.sleep(settleMs);
            }
            if (!Files.isRegularFile(file)) {
                return;
            }
            String name = file.getFileName().toString();
            long mtime = Files.getLastModifiedTime(file).toMillis();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("path", file.toAbsolutePath().toString());
            payload.put("name", name);
            payload.put("ext", extOf(name));
            payload.put("sizeBytes", Files.size(file));
            payload.put("modifiedAt", mtime);
            listener.emit(payload, "file:" + name + ":" + Files.size(file) + ":" + mtime);
        } catch (IOException e) {
            System.err.println("[relay] skipping unreadable file " + file + ": " + e);
        }
    }

    private static String extOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
    }

    @Override
    public void close() {
        running = false;
        try {
            if (watchService != null) {
                watchService.close();
            }
        } catch (IOException ignored) {
        }
        if (thread != null) {
            thread.interrupt();
        }
    }
}
