package com.dobby.price_alert.runners;

import com.dobby.price_alert.dto.DashboardUsStock;
import com.dobby.price_alert.dto.StockConfig;
import com.dobby.price_alert.dto.YahooStockData;
import com.dobby.price_alert.service.DashboardUsJsonService;
import com.dobby.price_alert.service.StockConfigService;
import com.dobby.price_alert.service.YahooFinanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
@Order(2)
@ConditionalOnProperty(
        name = "app.runners.yahoo.enabled",
        havingValue = "true"
)
public class YahooFinanceRunner implements CommandLineRunner {

    private final StockConfigService stockConfigService;
    private final YahooFinanceService yahooFinanceService;
    private final DashboardUsJsonService dashboardUsJsonService;

    @Override
    public void run(String... args) {

        log.info("========== US STOCK DASHBOARD RUNNER STARTED ==========");

        List<StockConfig> usStocks = stockConfigService.loadStockConfig()
                .stream()
                .filter(stock -> "US".equalsIgnoreCase(stock.getSheet()))
                .toList();

        log.info("US stocks found in configuration: {}", usStocks.size());

        List<DashboardUsStock> dashboardStocks = new ArrayList<>();

        for (StockConfig config : usStocks) {

            try {
                DashboardUsStock stock = processStock(config);

                if (stock != null) {
                    dashboardStocks.add(stock);
                }

            } catch (Exception e) {
                log.error("Failed to process US stock: {}",
                        config.getSymbol(), e);
            }
        }

        dashboardUsJsonService.write(dashboardStocks);

        log.info("US stocks successfully processed: {} / {}",
                dashboardStocks.size(), usStocks.size());

        log.info("========== US STOCK DASHBOARD RUNNER COMPLETED ==========");
    }

    private DashboardUsStock processStock(StockConfig config) {

        log.info("Fetching Yahoo Finance data for: {}", config.getSymbol());

        YahooStockData yahooData =
                yahooFinanceService.getStockData(config.getSymbol());

        DashboardUsStock stock = new DashboardUsStock();

        stock.setSymbol(yahooData.symbol());
        stock.setCompanyName(yahooData.companyName());
        stock.setCurrentPrice(yahooData.currentPrice());
        stock.setAlertPrice(config.getAlertPrice());
        stock.setPreviousClose(yahooData.close());
        stock.setChangePercent(yahooData.changePercent());
        stock.setDayLow(yahooData.low());
        stock.setSheet(config.getSheet());

        BigDecimal currentPrice = yahooData.currentPrice();
        BigDecimal alertPrice = config.getAlertPrice();

        if (currentPrice != null && alertPrice != null) {

            BigDecimal distance = currentPrice
                    .subtract(alertPrice)
                    .divide(alertPrice, 4, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100));

            stock.setDistance(distance);

            stock.setStatus(
                    currentPrice.compareTo(alertPrice) <= 0
                            ? "TRIGGERED"
                            : "ABOVE"
            );
        }

        log.info("{} | Price: {} | Change: {}% | Alert: {}",
                config.getSymbol(),
                yahooData.currentPrice(),
                yahooData.changePercent(),
                config.getAlertPrice());

        return stock;
    }
}