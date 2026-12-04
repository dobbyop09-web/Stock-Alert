
package com.dobby.price_alert.client;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
@Component
public class YahooFinanceClient {

    private final RestTemplate restTemplate;

    private static final String YAHOO_URL =
            "https://query1.finance.yahoo.com/v8/finance/chart/";

    public YahooFinanceClient(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }


    public String getStockData(String symbol) {

        String url = YAHOO_URL + symbol
                + "?interval=1d&range=1d";

        HttpHeaders headers = new HttpHeaders();

        headers.set("User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36");

        headers.set("Accept", "application/json");
        headers.set("Accept-Language", "en-US,en;q=0.9");

        HttpEntity<Void> entity = new HttpEntity<>(headers);

        ResponseEntity<String> response = restTemplate.exchange(
                url,
                HttpMethod.GET,
                entity,
                String.class
        );

        return response.getBody();
    }

}
