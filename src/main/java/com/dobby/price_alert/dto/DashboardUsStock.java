package com.dobby.price_alert.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class DashboardUsStock {

    private String symbol;
    private String companyName;
    private BigDecimal currentPrice;
    private BigDecimal alertPrice;
    private BigDecimal previousClose;
    private BigDecimal changePercent;
    private BigDecimal distance;
    private BigDecimal dayLow;
    private String status;
    private String sheet;
}