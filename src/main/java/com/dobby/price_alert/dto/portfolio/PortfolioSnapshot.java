package com.dobby.price_alert.dto.portfolio;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class PortfolioSnapshot {

    private String date;

    private BigDecimal investedValue;

    private BigDecimal currentValue;

    private BigDecimal profitLoss;

    private BigDecimal profitLossPercent;

    private String type;

    private Integer holdingCount;

    // Legacy compatibility fields for older history rows where US values
    // were nested inside a STOCK snapshot. New records use type="US" and
    // the standard investedValue/currentValue fields in USD.
    @Builder.Default
    private BigDecimal usdInvestedValue = BigDecimal.ZERO;

    @Builder.Default
    private BigDecimal usdCurrentValue = BigDecimal.ZERO;

    @Builder.Default
    private BigDecimal usdProfitLoss = BigDecimal.ZERO;

    @Builder.Default
    private BigDecimal usdProfitLossPercent = BigDecimal.ZERO;

    @Builder.Default
    private Integer usdHoldingCount = 0;
}
