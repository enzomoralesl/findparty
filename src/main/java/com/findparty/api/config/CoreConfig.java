package com.findparty.api.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Infra geral: relógio injetável (testes usam Clock fixo), @Async (virtual threads via
 * spring.threads.virtual.enabled), agendamentos e @Retryable nativo do Spring Framework 7.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
@EnableScheduling
@EnableResilientMethods
public class CoreConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
