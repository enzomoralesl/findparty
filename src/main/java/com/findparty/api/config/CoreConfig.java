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
// proxy por classe: o @Retryable fica no método da implementação (TicketmasterEventProvider), e com proxy por
// interface (o padrão) a chamada chega pelo método de EventProvider, que não tem a anotação: não haveria retry.
@EnableResilientMethods(proxyTargetClass = true)
public class CoreConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
