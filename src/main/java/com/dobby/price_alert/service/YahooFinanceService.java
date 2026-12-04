package com.dobby.price_alert.service;

import com.dobby.price_alert.client.YahooFinanceClient;
import com.dobby.price_alert.dto.YahooStockData;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

@Service
public class YahooFinanceService {

    private final YahooFinanceClient yahooFinanceClient;
    private final ObjectMapper objectMapper;

    public YahooFinanceService(
            YahooFinanceClient yahooFinanceClient,
            ObjectMapper objectMapper) {
        this.yahooFinanceClient = yahooFinanceClient;
        this.objectMapper = objectMapper;
    }

    public YahooStockData getStockData(String symbol) {

        try {
            String response = yahooFinanceClient.getStockData(symbol);

            JsonNode root = objectMapper.readTree(response);

            JsonNode result = root.path("chart")
                    .path("result")
                    .get(0);

            if (result == null || result.isMissingNode()) {
                throw new RuntimeException(
                        "No Yahoo Finance data found for " + symbol);
            }

            JsonNode meta = result.path("meta");

            String companyName = meta.path("longName").asText(symbol);

            BigDecimal currentPrice =
                    getDecimal(meta, "regularMarketPrice");

            BigDecimal low =
                    getDecimal(meta, "regularMarketDayLow");

            BigDecimal close =
                    getDecimal(meta, "chartPreviousClose");

            BigDecimal changePercent =
                    getDecimal(meta, "regularMarketChangePercent");

            return new YahooStockData(
                    symbol,
                    companyName,
                    currentPrice,
                    low,
                    close,
                    changePercent
            );

        } catch (Exception e) {
            throw new RuntimeException(
                    "Failed to fetch Yahoo Finance data for " + symbol, e);
        }
    }

    private BigDecimal getDecimal(JsonNode node, String field) {

        JsonNode value = node.path(field);

        if (value.isMissingNode() || value.isNull()) {
            return null;
        }

        return value.decimalValue();
    }
}