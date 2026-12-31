package com.bracco.ledgerflow.portfolio.history;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Bounded worker pool for independent portfolio reconstructions. */
@Configuration
@EnableAsync
public class HistoricalSnapshotExecutorConfiguration {
    @Bean(name = "historicalSnapshotExecutor")
    public ThreadPoolTaskExecutor historicalSnapshotExecutor(
            @Value("${ledgerflow.snapshot.max-concurrent-portfolios:2}") int workers) {
        if (workers < 1 || workers > 8) {
            throw new IllegalArgumentException("Snapshot worker count must be between 1 and 8");
        }
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(workers);
        executor.setMaxPoolSize(workers);
        executor.setQueueCapacity(workers);
        executor.setThreadNamePrefix("ledgerflow-snapshot-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
        return executor;
    }
}
