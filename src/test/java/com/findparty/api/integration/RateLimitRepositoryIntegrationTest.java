package com.findparty.api.integration;

import java.time.Instant;

import com.findparty.api.repository.ratelimit.RateLimitRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** O UPSERT do rate limit distribuído conta corretamente por chave e janela no Postgres real. */
class RateLimitRepositoryIntegrationTest extends AbstractIntegrationTest {

    @Autowired RateLimitRepository repository;

    @Test
    void countsPerKeyAndWindow() {
        Instant window = Instant.parse("2026-01-01T10:00:00Z");
        assertThat(repository.hit("WRITE:u:1", window)).isEqualTo(1);
        assertThat(repository.hit("WRITE:u:1", window)).isEqualTo(2);
        assertThat(repository.hit("WRITE:u:2", window)).isEqualTo(1);
        assertThat(repository.hit("WRITE:u:1", window.plusSeconds(60))).isEqualTo(1);

        assertThat(repository.deleteWindowsBefore(window.plusSeconds(60))).isEqualTo(2);
    }
}
