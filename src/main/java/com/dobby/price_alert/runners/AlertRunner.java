package com.dobby.price_alert.runners;

import com.dobby.price_alert.constants.PortfolioConstants;
import com.dobby.price_alert.constants.SheetType;
import com.dobby.price_alert.dto.DashboardStock;
import com.dobby.price_alert.dto.DashboardUsStock;
import com.dobby.price_alert.dto.KotakScrip;
import com.dobby.price_alert.dto.StockConfig;
import com.dobby.price_alert.dto.portfolio.PortfolioData;
import com.dobby.price_alert.dto.portfolio.PortfolioSnapshot;
import com.dobby.price_alert.service.*;
import com.dobby.price_alert.service.DashboardUsJsonService;
import com.dobby.price_alert.service.kotak.KotakScripLookupService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

@Component
@ConditionalOnProperty(
        name = "app.runners.alert.enabled",
        havingValue = "true"
)
@Order(1)
public class AlertRunner implements CommandLineRunner {

    private static final Logger log =
            LoggerFactory.getLogger(AlertRunner.class);

    private final CsvReaderService csvReaderService;
    private final DashboardJsonService dashboardJsonService;
    private final DashboardUsJsonService dashboardUsJsonService;
    private final DashBoardMetaDataService dashBoardMetaDataService;
    private final StockAlertService stockAlertService;
    private final PortfolioSnapshotService portfolioSnapshotService;
    private final KotakScripLookupService kotakScripLookupService;
    private final MarketDataToggleService marketDataToggleService;
    private final StockConfigService stockConfigService;
    private final JsonStockConfigService jsonStockConfigService;
    private final RunnerExecutionSelector runnerExecutionSelector;

    private final List<DashboardStock> dashboard = new ArrayList<>();

    public AlertRunner(
            CsvReaderService csvReaderService,
            DashboardJsonService dashboardJsonService,
            DashboardUsJsonService dashboardUsJsonService,
            DashBoardMetaDataService dashBoardMetaDataService,
            StockAlertService stockAlertService,
            PortfolioSnapshotService portfolioSnapshotService, KotakScripLookupService kotakScripLookupService, MarketDataToggleService marketDataToggleService, StockConfigService stockConfigService, JsonStockConfigService jsonStockConfigService, RunnerExecutionSelector runnerExecutionSelector
    ) {
        this.csvReaderService = csvReaderService;
        this.dashboardJsonService = dashboardJsonService;
        this.dashboardUsJsonService = dashboardUsJsonService;
        this.dashBoardMetaDataService = dashBoardMetaDataService;
        this.stockAlertService = stockAlertService;
        this.portfolioSnapshotService = portfolioSnapshotService;
        this.kotakScripLookupService = kotakScripLookupService;
        this.marketDataToggleService = marketDataToggleService;
        this.stockConfigService = stockConfigService;
        this.jsonStockConfigService = jsonStockConfigService;
        this.runnerExecutionSelector = runnerExecutionSelector;
    }

    @Override
    public void run(String... args) throws Exception {

        if (!runnerExecutionSelector.shouldRun("alert")) {
            log.info("Skipping AlertRunner in manual execution mode.");
            return;
        }
        log.info("========== STOCK ALERT JOB STARTED ==========");

        long startTime = System.currentTimeMillis();

        Set<String> triggeredToday =
                stockAlertService.getAllTriggeredToday();

        String marketDataProvider =
                marketDataToggleService.getMarketDataProvider();


        log.info("Market data provider: {}", marketDataProvider);

        List<StockConfig> stockConfigs =
                stockConfigService.loadStockConfig();

        log.info(
                "Loaded {} stocks from stock-config.json",
                stockConfigs.size()
        );

        log.info("Processing stocks from stock-config.json...");

        dashboard.addAll(
                jsonStockConfigService.processStocks(
                        triggeredToday
                )
        );

        log.info(
                "JSON stock processing completed. Records: {}",
                dashboard.size()
        );
        /*
         * Read all configured sheets.
         */
        // Map<String, KotakScrip> scripMap = new HashMap<>();
        // if("KOTAK".equalsIgnoreCase(marketDataProvider)){
        //    scripMap = kotakScripLookupService.loadNseScripMap();
        // }


//        for (SheetType sheet : SheetType.values()) {
//            if ("KOTAK".equalsIgnoreCase(marketDataProvider)) {
//
//                dashboard.addAll(
//                        csvReaderService.readCsvAndCheckKotakAlerts(
//                                sheet.getSheetConfig(),
//                                triggeredToday,
//                                scripMap
//                        )
//                );
//
//            } else {
//
//                dashboard.addAll(
//                        csvReaderService.readCsvAndCheckAlerts(
//                                sheet.getSheetConfig(),
//                                triggeredToday
//                        )
//                );
//            }
//        }

        log.info("Preparing to write dashboard JSON...");
        log.info("Total dashboard records: {}", dashboard.size());

        /*
         * Write dashboard JSON.
         */
        dashboardJsonService.write(dashboard);

        /*
         * Update portfolio daily snapshots.
         */
        DayOfWeek today = LocalDate.now().getDayOfWeek();

        if (today != DayOfWeek.SATURDAY && today != DayOfWeek.SUNDAY) {
            updatePortfolioSnapshots();
        }

        long endTime = System.currentTimeMillis();

        dashBoardMetaDataService.buildAndWrite(
                endTime - startTime
        );

        log.info(
                "========== STOCK ALERT JOB COMPLETED =========="
        );
    }


    /*
     * ============================================================
     * UPDATE ALL PORTFOLIO SNAPSHOTS
     * ============================================================
     */

    private void updatePortfolioSnapshots() {

        List<DashboardUsStock> usDashboard;
        try {
            usDashboard = dashboardUsJsonService.readLatest();
            log.info("Loaded {} US dashboard records for portfolio snapshots",
                    usDashboard.size());
        } catch (Exception e) {
            // A US dashboard read failure must not prevent Indian snapshots.
            log.error("Could not load US dashboard for portfolio snapshots; continuing with Indian holdings only", e);
            usDashboard = Collections.emptyList();
        }

        updatePortfolioSnapshot(
                PortfolioConstants.DOBBY_PORTFOLIO,
                PortfolioConstants.DOBBY_PORTFOLIO_HISTORY,
                usDashboard
        );

        updatePortfolioSnapshot(
                PortfolioConstants.AMAN_PORTFOLIO,
                PortfolioConstants.AMAN_PORTFOLIO_HISTORY,
                usDashboard
        );
    }


    /*
     * ============================================================
     * UPDATE ONE PORTFOLIO
     * ============================================================
     */

    private void updatePortfolioSnapshot(
            String portfolioObjectKey,
            String historyObjectKey,
            List<DashboardUsStock> usDashboard
    ) {

        try {

            /*
             * Load current portfolio.
             */
            PortfolioData portfolioData =
                    portfolioSnapshotService.loadPortfolio(
                            portfolioObjectKey
                    );


            // Indian equities: INR values, type=STOCK.
            PortfolioSnapshot stockSnapshot =
                    portfolioSnapshotService.calculateSnapshot(
                            portfolioData,
                            dashboard,
                            usDashboard,
                            "STOCK"
                    );
            portfolioSnapshotService.saveDailySnapshot(
                    historyObjectKey,
                    stockSnapshot
            );
            log.info(
                    "INDIA STOCK | Invested: {}, Current: {}, P&L: {}% | Holdings: {}",
                    stockSnapshot.getInvestedValue(),
                    stockSnapshot.getCurrentValue(),
                    stockSnapshot.getProfitLossPercent(),
                    stockSnapshot.getHoldingCount()
            );

            // US equities: USD values, type=US. These are never combined
            // with the Indian STOCK snapshot in the stored history.
            PortfolioSnapshot usSnapshot =
                    portfolioSnapshotService.calculateSnapshot(
                            portfolioData,
                            dashboard,
                            usDashboard,
                            "US"
                    );
            portfolioSnapshotService.saveDailySnapshot(
                    historyObjectKey,
                    usSnapshot
            );
            log.info(
                    "US STOCK | Invested: {} USD, Current: {} USD, P&L: {}% | Holdings: {}",
                    usSnapshot.getInvestedValue(),
                    usSnapshot.getCurrentValue(),
                    usSnapshot.getProfitLossPercent(),
                    usSnapshot.getHoldingCount()
            );

            // ETFs remain independent from both Indian and US equities.
            PortfolioSnapshot etfSnapshot =
                    portfolioSnapshotService.calculateSnapshot(
                            portfolioData,
                            dashboard,
                            usDashboard,
                            "ETF"
                    );
            portfolioSnapshotService.saveDailySnapshot(
                    historyObjectKey,
                    etfSnapshot
            );
            log.info(
                    "ETF | Invested: {}, Current: {}, P&L: {}% | Holdings: {}",
                    etfSnapshot.getInvestedValue(),
                    etfSnapshot.getCurrentValue(),
                    etfSnapshot.getProfitLossPercent(),
                    etfSnapshot.getHoldingCount()
            );

        } catch (Exception e) {

            /*
             * Don't fail the entire stock dashboard job
             * if portfolio snapshot processing fails.
             */
            log.error(
                    "Failed to update portfolio snapshot: {}",
                    portfolioObjectKey,
                    e
            );
        }
    }
}
