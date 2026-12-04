package com.dobby.price_alert.dto;

import java.math.BigDecimal;

public record YahooStockData(
        String symbol,
        String companyName,
        BigDecimal currentPrice,
        BigDecimal low,
        BigDecimal close,
        BigDecimal changePercent
) {
}