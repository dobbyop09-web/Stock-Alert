package com.dobby.price_alert.config;

import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.cookie.BasicCookieStore;
import org.apache.hc.client5.http.cookie.CookieStore;
import org.apache.hc.client5.http.cookie.StandardCookieSpec;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class WebClientConfig {

    @Value("${nse.user-agent}")
    private String userAgent;

    @Bean
    public CookieStore nseCookieStore() {
        return new BasicCookieStore();
    }

    @Bean
    public RestClient nseRestClient(CookieStore nseCookieStore) {
        RequestConfig config = RequestConfig.custom()
                .setCookieSpec(StandardCookieSpec.RELAXED)
                .setConnectTimeout(Timeout.ofSeconds(10))
                .setResponseTimeout(Timeout.ofSeconds(15))
                .build();

        CloseableHttpClient client = HttpClients.custom()
                .setDefaultRequestConfig(config)
                .setDefaultCookieStore(nseCookieStore)
                .build(); // follows redirects, decodes gzip/deflate automatically

        return RestClient.builder()
                .requestFactory(new HttpComponentsClientHttpRequestFactory(client))
                .defaultHeader(HttpHeaders.USER_AGENT, userAgent)
                .defaultHeader(HttpHeaders.ACCEPT, "*/*")
                .defaultHeader(HttpHeaders.ACCEPT_ENCODING, "gzip, deflate") // no "br"
                .defaultHeader(HttpHeaders.ACCEPT_LANGUAGE, "en-US,en;q=0.9")
                .defaultHeader(HttpHeaders.CONNECTION, "keep-alive")
                .build();
    }
}