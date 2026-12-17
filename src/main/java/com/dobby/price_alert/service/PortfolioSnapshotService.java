package com.dobby.price_alert.service;

import com.dobby.price_alert.dto.DashboardStock;
import com.dobby.price_alert.dto.DashboardUsStock;
import com.dobby.price_alert.dto.portfolio.PortfolioData;
import com.dobby.price_alert.dto.portfolio.PortfolioHistory;
import com.dobby.price_alert.dto.portfolio.PortfolioHolding;
import com.dobby.price_alert.dto.portfolio.PortfolioSnapshot;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PortfolioSnapshotService {

    private static final ZoneId INDIA_ZONE =
            ZoneId.of("Asia/Kolkata");

    private static final String ETF_SHEET =
            "Etf";

    private final R2UploadService r2UploadService;
    private final ObjectMapper objectMapper;

    public PortfolioSnapshotService(
            R2UploadService r2UploadService,
            ObjectMapper objectMapper
    ) {
        this.r2UploadService = r2UploadService;
        this.objectMapper = objectMapper;
    }


    /*
     * ============================================================
     * LOAD CURRENT PORTFOLIO
     * ============================================================
     */

    public PortfolioData loadPortfolio(
            String portfolioObjectKey
    ) {

        Path portfolioFile =
                r2UploadService.download(portfolioObjectKey);

        if (portfolioFile == null) {

            throw new RuntimeException(
                    "Portfolio file not found in R2: "
                            + portfolioObjectKey
            );
        }

        try {

            PortfolioData portfolioData =
                    objectMapper.readValue(
                            Files.readString(portfolioFile),
                            PortfolioData.class
                    );

            Files.deleteIfExists(portfolioFile);

            return portfolioData;

        } catch (Exception e) {

            throw new RuntimeException(
                    "Failed to read portfolio data from R2: "
                            + portfolioObjectKey,
                    e
            );
        }
    }


    /*
     * ============================================================
     * CALCULATE DAILY SNAPSHOT
     *
     * type = "STOCK" (Indian stocks), "US" (US stocks), or "ETF".
     * Each type writes its own snapshot row. For US rows, the standard
     * investedValue/currentValue/profitLoss fields are denominated in USD.
     * ============================================================
     */

    public PortfolioSnapshot calculateSnapshot(
            PortfolioData portfolioData,
            List<DashboardStock> dashboardStocks,
            String type
    ) {
        return calculateSnapshot(
                portfolioData,
                dashboardStocks,
                List.of(),
                type
        );
    }

    public PortfolioSnapshot calculateSnapshot(
            PortfolioData portfolioData,
            List<DashboardStock> dashboardStocks,
            List<DashboardUsStock> dashboardUsStocks,
            String type
    ) {
        String snapshotType = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!List.of("STOCK", "US", "ETF").contains(snapshotType)) {
            throw new IllegalArgumentException(
                    "Unsupported portfolio snapshot type: " + type
            );
        }

        List<DashboardStock> indianDashboard =
                dashboardStocks == null ? List.of() : dashboardStocks;
        List<DashboardUsStock> usDashboard =
                dashboardUsStocks == null ? List.of() : dashboardUsStocks;

        Map<String, DashboardStock> dashboardStockMap =
                indianDashboard.stream()
                        .filter(stock -> stock.getSymbol() != null)
                        .collect(Collectors.toMap(
                                stock -> normalizeSymbol(stock.getSymbol()),
                                Function.identity(),
                                (existing, replacement) -> existing
                        ));

        Map<String, DashboardUsStock> dashboardUsStockMap =
                usDashboard.stream()
                        .filter(stock -> stock.getSymbol() != null)
                        .collect(Collectors.toMap(
                                stock -> normalizeSymbol(stock.getSymbol()),
                                Function.identity(),
                                (existing, replacement) -> existing
                        ));

        BigDecimal totalInvestedValue = BigDecimal.ZERO;
        BigDecimal totalCurrentValue = BigDecimal.ZERO;
        int holdingCount = 0;

        for (PortfolioHolding holding : portfolioData.getHoldings()) {
            if (holding.getQuantity() == null ||
                    holding.getQuantity().compareTo(BigDecimal.ZERO) <= 0 ||
                    holding.getBuyPrice() == null ||
                    holding.getSymbol() == null) {
                continue;
            }

            String symbol = normalizeSymbol(holding.getSymbol());
            BigDecimal currentPrice;

            if ("US".equals(snapshotType)) {
                DashboardUsStock dashboardStock = dashboardUsStockMap.get(symbol);
                if (dashboardStock == null) {
                    continue;
                }

                currentPrice = dashboardStock.getCurrentPrice();
            } else {
                DashboardStock dashboardStock = dashboardStockMap.get(symbol);
                if (dashboardStock == null) {
                    continue;
                }

                boolean isEtf = ETF_SHEET.equalsIgnoreCase(dashboardStock.getSheet());
                if ("ETF".equals(snapshotType) != isEtf) {
                    continue;
                }

                currentPrice = dashboardStock.getCurrentPrice();
            }

            // Use the latest dashboard price, then the portfolio's saved price,
            // and finally the buy price so a missing quote does not create a crash.
            if (currentPrice == null) {
                currentPrice = holding.getCurrentPrice() != null
                        ? holding.getCurrentPrice()
                        : holding.getBuyPrice();
            }

            BigDecimal quantity = holding.getQuantity();
            BigDecimal investedValue = holding.getBuyPrice().multiply(quantity);
            BigDecimal currentValue = currentPrice.multiply(quantity);

            totalInvestedValue = totalInvestedValue.add(investedValue);
            totalCurrentValue = totalCurrentValue.add(currentValue);
            holdingCount++;
        }

        BigDecimal profitLoss = totalCurrentValue.subtract(totalInvestedValue);
        BigDecimal profitLossPercent = calculatePercent(
                profitLoss,
                totalInvestedValue
        );

        return PortfolioSnapshot.builder()
                .date(LocalDate.now(INDIA_ZONE).toString())
                .type(snapshotType)
                .investedValue(round2(totalInvestedValue))
                .currentValue(round2(totalCurrentValue))
                .profitLoss(round2(profitLoss))
                .profitLossPercent(profitLossPercent)
                .holdingCount(holdingCount)
                // Legacy usd* fields intentionally remain at zero. New US
                // snapshots use the standard fields above with type="US".
                .build();
    }

    private String normalizeSymbol(String symbol) {
        return symbol == null ? "" : symbol.trim().toUpperCase(Locale.ROOT);
    }

    private BigDecimal calculatePercent(
            BigDecimal profitLoss,
            BigDecimal investedValue
    ) {
        if (investedValue == null || investedValue.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        return profitLoss
                .divide(investedValue, 6, RoundingMode.HALF_UP)
                .multiply(BigDecimal.valueOf(100))
                .setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal round2(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }


    /*
     * ============================================================
     * LOAD PORTFOLIO HISTORY
     * ============================================================
     */

    public PortfolioHistory loadPortfolioHistory(
            String historyObjectKey
    ) {

        Path historyFile =
                r2UploadService.download(
                        historyObjectKey
                );


        /*
         * History file does not exist yet.
         */
        if (historyFile == null) {

            return PortfolioHistory.builder()
                    .build();
        }


        try {

            PortfolioHistory portfolioHistory =
                    objectMapper.readValue(
                            Files.readString(historyFile),
                            PortfolioHistory.class
                    );


            Files.deleteIfExists(historyFile);


            return portfolioHistory;

        } catch (Exception e) {

            throw new RuntimeException(
                    "Failed to read portfolio history from R2: "
                            + historyObjectKey,
                    e
            );
        }
    }


    /*
     * ============================================================
     * ADD OR UPDATE DAILY SNAPSHOT
     *
     * Date + Type together identify a snapshot.
     *
     * Example:
     *
     * 2026-09-14 + STOCK
     * 2026-09-14 + ETF
     *
     * ============================================================
     */

    public PortfolioHistory updateDailySnapshot(
            PortfolioHistory portfolioHistory,
            PortfolioSnapshot newSnapshot
    ) {

        // Once typed snapshots are written for a date, remove any legacy
        // untyped combined record for that same date. Otherwise the UI could
        // prefer the old combined row and hide the new STOCK / US / ETF rows.
        portfolioHistory.getSnapshots().removeIf(existing ->
                Objects.equals(existing.getDate(), newSnapshot.getDate()) &&
                        (existing.getType() == null || existing.getType().isBlank())
        );

        boolean snapshotUpdated = false;

        for (int i = 0;
             i < portfolioHistory.getSnapshots().size();
             i++) {

            PortfolioSnapshot existingSnapshot =
                    portfolioHistory.getSnapshots().get(i);

            boolean sameDate = Objects.equals(
                    existingSnapshot.getDate(),
                    newSnapshot.getDate()
            );

            boolean sameType = existingSnapshot.getType() != null &&
                    newSnapshot.getType() != null &&
                    existingSnapshot.getType().equalsIgnoreCase(newSnapshot.getType());

            // Same date + same type: replace today's snapshot.
            if (sameDate && sameType) {
                portfolioHistory.getSnapshots().set(i, newSnapshot);
                snapshotUpdated = true;
                break;
            }
        }


        /*
         * No snapshot for this date/type:
         * add a new one.
         */
        if (!snapshotUpdated) {

            portfolioHistory
                    .getSnapshots()
                    .add(
                            newSnapshot
                    );
        }


        /*
         * Update history timestamp.
         */
        portfolioHistory.setLastUpdated(
                Instant.now().toString()
        );


        return portfolioHistory;
    }


    /*
     * ============================================================
     * SAVE PORTFOLIO HISTORY TO R2
     * ============================================================
     */

    public void savePortfolioHistory(
            PortfolioHistory portfolioHistory,
            String historyObjectKey
    ) {

        Path tempFile = null;


        try {

            tempFile =
                    Files.createTempFile(
                            "portfolio-history-",
                            ".json"
                    );


            objectMapper
                    .writerWithDefaultPrettyPrinter()
                    .writeValue(
                            tempFile.toFile(),
                            portfolioHistory
                    );


            r2UploadService.upload(
                    tempFile,
                    historyObjectKey
            );


        } catch (Exception e) {

            throw new RuntimeException(
                    "Failed to save portfolio history to R2: "
                            + historyObjectKey,
                    e
            );

        } finally {

            if (tempFile != null) {

                try {

                    Files.deleteIfExists(
                            tempFile
                    );

                } catch (Exception ignored) {
                    // Nothing else to do here.
                }
            }
        }
    }


    /*
     * ============================================================
     * SAVE DAILY SNAPSHOT
     * ============================================================
     */

    public void saveDailySnapshot(
            String historyObjectKey,
            PortfolioSnapshot snapshot
    ) {

        PortfolioHistory portfolioHistory =
                loadPortfolioHistory(
                        historyObjectKey
                );


        PortfolioHistory updatedHistory =
                updateDailySnapshot(
                        portfolioHistory,
                        snapshot
                );


        savePortfolioHistory(
                updatedHistory,
                historyObjectKey
        );
    }
}
