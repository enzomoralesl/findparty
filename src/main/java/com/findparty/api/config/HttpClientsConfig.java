package com.findparty.api.config;

import java.time.Duration;

import com.findparty.api.integration.events.ticketmaster.TicketmasterClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

/** Clientes HTTP declarativos (interfaces @HttpExchange) para APIs externas. */
@Configuration(proxyBeanMethods = false)
public class HttpClientsConfig {

    @Bean
    TicketmasterClient ticketmasterClient(RestClient.Builder builder, AppProperties props) {
        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(20));
        RestClient restClient = builder.clone()
                .baseUrl(props.sync().ticketmaster().baseUrl())
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .requestFactory(requestFactory)
                .build();
        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(restClient))
                .build()
                .createClient(TicketmasterClient.class);
    }
}
