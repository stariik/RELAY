package io.relay.server.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "relay")
public class RelayProperties {

    private String dataDir = "./data";
    private String pipelinesDir = "./pipelines";
    private int workers = 4;
    /** auto | memory | redis */
    private String queue = "auto";
    private String redisHost = "localhost";
    private int redisPort = 6379;
    private int queueCapacity = 10_000;

    public String getDataDir() {
        return dataDir;
    }

    public void setDataDir(String dataDir) {
        this.dataDir = dataDir;
    }

    public String getPipelinesDir() {
        return pipelinesDir;
    }

    public void setPipelinesDir(String pipelinesDir) {
        this.pipelinesDir = pipelinesDir;
    }

    public int getWorkers() {
        return workers;
    }

    public void setWorkers(int workers) {
        this.workers = workers;
    }

    public String getQueue() {
        return queue;
    }

    public void setQueue(String queue) {
        this.queue = queue;
    }

    public String getRedisHost() {
        return redisHost;
    }

    public void setRedisHost(String redisHost) {
        this.redisHost = redisHost;
    }

    public int getRedisPort() {
        return redisPort;
    }

    public void setRedisPort(int redisPort) {
        this.redisPort = redisPort;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }
}
