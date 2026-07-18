package io.relay.server.config;

import io.relay.core.dlq.DeadLetterStore;
import io.relay.core.engine.ComponentRegistry;
import io.relay.core.engine.Engine;
import io.relay.core.engine.StatsTracker;
import io.relay.core.idempotency.IdempotencyStore;
import io.relay.core.journal.Journal;
import io.relay.core.queue.EventQueue;
import io.relay.core.queue.InMemoryEventQueue;
import io.relay.core.timetravel.TimeTravelService;
import io.relay.server.queue.RedisEventQueue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

@Configuration
public class EngineConfig {

    private static final Logger log = LoggerFactory.getLogger(EngineConfig.class);

    @Bean
    public EventQueue eventQueue(RelayProperties props) {
        String mode = props.getQueue().toLowerCase();
        if (mode.equals("redis") || mode.equals("auto")) {
            try {
                EventQueue q = new RedisEventQueue(props.getRedisHost(), props.getRedisPort());
                log.info("queue backend: redis @ {}:{}", props.getRedisHost(), props.getRedisPort());
                return q;
            } catch (Exception e) {
                if (mode.equals("redis")) {
                    throw new IllegalStateException("relay.queue=redis but Redis is unreachable at "
                            + props.getRedisHost() + ":" + props.getRedisPort(), e);
                }
                log.info("no local Redis detected ({}), using in-memory queue", e.getMessage());
            }
        }
        return new InMemoryEventQueue(props.getQueueCapacity());
    }

    @Bean
    public ComponentRegistry componentRegistry() {
        return ComponentRegistry.withDefaults();
    }

    @Bean(destroyMethod = "close")
    public Engine engine(RelayProperties props, EventQueue queue, ComponentRegistry registry) {
        Path dataDir = Path.of(props.getDataDir());
        Engine engine = new Engine(dataDir, queue, new Journal(dataDir), new DeadLetterStore(dataDir),
                new IdempotencyStore(dataDir), new StatsTracker(), registry, props.getWorkers());
        loadPipelines(engine, Path.of(props.getPipelinesDir()));
        engine.start();
        return engine;
    }

    @Bean
    public TimeTravelService timeTravelService(Engine engine, RelayProperties props) {
        return new TimeTravelService(engine.journal(), engine.registry(), Path.of(props.getDataDir()));
    }

    private void loadPipelines(Engine engine, Path dir) {
        if (!Files.isDirectory(dir)) {
            log.warn("pipelines dir {} does not exist — starting with no pipelines", dir.toAbsolutePath());
            return;
        }
        List<Path> files;
        try (Stream<Path> s = Files.list(dir)) {
            files = s.filter(p -> p.toString().endsWith(".yaml") || p.toString().endsWith(".yml"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("cannot list pipelines dir " + dir, e);
        }
        for (Path file : files) {
            try {
                var pipeline = engine.register(Files.readString(file));
                log.info("loaded pipeline '{}' from {}", pipeline.def.id, file.getFileName());
            } catch (Exception e) {
                log.error("skipping invalid pipeline {}: {}", file.getFileName(), e.getMessage());
            }
        }
    }
}
