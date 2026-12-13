package com.findparty.api.repository.sync;

import java.time.LocalDate;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Contador diário de chamadas a provedores externos (tabela provider_daily_usage). */
@Repository
public class ProviderUsageRepository {

    private final JdbcClient jdbc;

    public ProviderUsageRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Conta uma chamada, atomicamente, e retorna o total do dia. */
    public int increment(String provider, LocalDate day) {
        return jdbc.sql("""
                        insert into provider_daily_usage (provider, usage_date, calls)
                        values (:provider, :day, 1)
                        on conflict (provider, usage_date)
                        do update set calls = provider_daily_usage.calls + 1
                        returning calls
                        """)
                .param("provider", provider)
                .param("day", day)
                .query(Integer.class)
                .single();
    }

    public int deleteBefore(LocalDate day) {
        return jdbc.sql("delete from provider_daily_usage where usage_date < :day")
                .param("day", day)
                .update();
    }
}
