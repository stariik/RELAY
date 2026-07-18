package io.relay.core.idempotency;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Persistent seen-set per pipeline: one append-only key file each, loaded lazily.
 * Sources derive natural keys (file name+size+mtime, RSS guid, HTTP header/body
 * hash), so a re-delivered event is recognized even across restarts.
 */
public class IdempotencyStore {

    private final Path dir;
    private final Map<String, Set<String>> perPipeline = new HashMap<>();

    public IdempotencyStore(Path dataDir) {
        this.dir = dataDir.resolve("idempotency");
        try {
            Files.createDirectories(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Returns true the first time a key is seen for a pipeline, false on duplicates. */
    public synchronized boolean firstSeen(String pipelineId, String key) {
        String safe = key.replace('\n', '_').replace('\r', '_');
        Set<String> keys = perPipeline.computeIfAbsent(pipelineId, this::load);
        if (!keys.add(safe)) {
            return false;
        }
        try {
            Files.writeString(fileFor(pipelineId), safe + System.lineSeparator(),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return true;
    }

    private Set<String> load(String pipelineId) {
        Path f = fileFor(pipelineId);
        Set<String> keys = new HashSet<>();
        if (Files.exists(f)) {
            try {
                keys.addAll(Files.readAllLines(f));
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return keys;
    }

    private Path fileFor(String pipelineId) {
        return dir.resolve(pipelineId + ".keys");
    }
}
