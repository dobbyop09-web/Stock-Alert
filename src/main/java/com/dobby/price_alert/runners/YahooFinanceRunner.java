package com.dobby.price_alert.runners;

import com.dobby.price_alert.dto.*;
import com.dobby.price_alert.service.*;
import com.dobby.price_alert.service.DashboardUsJsonService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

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
    private final StockAlertService stockAlertService;
    private final StockProcessingService stockProcessingService;

    @Value("${app.runners.yahoo.enforce-time-restriction:false}")
    private boolean enforceTimeRestriction;

    @Autowired
    private RunnerExecutionSelector runnerExecutionSelector;

    @Override
    public void run(String... args) {
        if (!runnerExecutionSelector.shouldRun("yahoo")) {
            log.info("Skipping Yahoo Finance Runner in manual execution mode.");
            return;
        }

        if (enforceTimeRestriction) {

            LocalTime currentTime = LocalTime.now(
                    ZoneId.of("Asia/Kolkata")
            );

            LocalTime startTime = LocalTime.of(10, 0);
            LocalTime endTime = LocalTime.of(17, 30);

            if (!currentTime.isBefore(startTime)
                    && currentTime.isBefore(endTime)) {

                log.info("Yahoo Finance Runner skipped due to IST time restriction. Current time: {}",
                        currentTime);

                return;
            }
        }
        log.info("========== US STOCK DASHBOARD RUNNER STARTED ==========");

        Set<String> triggeredToday =
                stockAlertService.getAllTriggeredToday();
        List<StockConfig> usStocks = stockConfigService.loadStockConfig()
                .stream()
                .filter(stock -> "US".equalsIgnoreCase(stock.getSheet()))
                .toList();

        log.info("US stocks found in configuration: {}", usStocks.size());

        List<DashboardUsStock> dashboardStocks = new ArrayList<>();

        for (StockConfig config : usStocks) {

            try {
                DashboardUsStock stock = processStock(config, triggeredToday);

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


    private DashboardUsStock processStock(
            StockConfig config,
            Set<String> triggeredToday) {

        log.info("Fetching Yahoo Finance data for: {}", config.getSymbol());

        YahooStockData yahooData =
                yahooFinanceService.getStockData(config.getSymbol());

        // Convert Yahoo Finance response to MarketData
        MarketData marketData = new MarketData();

        marketData.setCompanyName(yahooData.companyName());
        marketData.setCurrentPrice(yahooData.currentPrice().doubleValue());
        marketData.setDayLow(yahooData.low().doubleValue());
        marketData.setPreviousPrice(yahooData.close().doubleValue());
        marketData.setChangePercent(yahooData.changePercent().doubleValue());
        marketData.setMarketCap(0);

        // Reuse existing alert processing:
        // Telegram notification + duplicate prevention + alert history
        stockProcessingService.processStock(
                config.getSymbol(),
                yahooData.companyName(),
                config.getSheet(),
                config.getAlertPrice(),
                marketData,
                triggeredToday,
                null,
                null
        );

        // Preserve the existing US dashboard structure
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