package com.findparty.api.service.sync;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** Executa jobs de sync em background (virtual threads via @Async). Bean separado para o proxy de @Async funcionar. */
@Component
public class SyncJobRunner {

    @Async
    public void runAsync(Runnable job) {
        job.run();
    }
}
