package com.findparty.api.repository.ratelimit;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Contadores de rate limit por janela fixa (tabela rate_limit_counters). */
@Repository
public class RateLimitRepository {

    private final JdbcClient jdbc;

    public RateLimitRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Incrementa atomicamente o contador da janela e retorna o total de hits nela. */
    public int hit(String bucketKey, Instant windowStart) {
        return jdbc.sql("""
                        insert into rate_limit_counters (bucket_key, window_start, hits)
                        values (:key, :windowStart, 1)
                        on conflict (bucket_key, window_start)
                        do update set hits = rate_limit_counters.hits + 1
                        returning hits
                        """)
                .param("key", bucketKey)
                .param("windowStart", OffsetDateTime.ofInstant(windowStart, ZoneOffset.UTC))
                .query(Integer.class)
                .single();
    }

    public int deleteWindowsBefore(Instant before) {
        return jdbc.sql("delete from rate_limit_counters where window_start < :before")
                .param("before", OffsetDateTime.ofInstant(before, ZoneOffset.UTC))
                .update();
    }
}
