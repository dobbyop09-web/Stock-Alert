package com.dobby.price_alert.service;

import com.dobby.price_alert.dto.DashboardUsStock;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class DashboardUsJsonService {

    private final ObjectMapper objectMapper;
    private final R2UploadService r2UploadService;

    private static final String LOCAL_FILE = "dashboard-us.json";
    private static final String R2_KEY = "dashboard-us.json";

    public void write(List<DashboardUsStock> stocks) {

        try {
            Path file = Path.of(LOCAL_FILE);

            Files.writeString(
                    file,
                    objectMapper.writerWithDefaultPrettyPrinter()
                            .writeValueAsString(stocks)
            );

            r2UploadService.upload(file, R2_KEY);

            log.info("US dashboard generated and uploaded successfully. Stocks: {}",
                    stocks.size());

        } catch (IOException e) {
            log.error("Failed to generate US dashboard JSON", e);
            throw new RuntimeException("Failed to generate US dashboard JSON", e);
        }
    }
    /**
     * Reads the latest US dashboard from R2 for portfolio snapshots.
     * A missing dashboard is treated as an empty US stock list.
     */
    public List<DashboardUsStock> readLatest() {
        Path file = r2UploadService.download(R2_KEY);

        if (file == null) {
            log.warn("US dashboard file not found in R2: {}", R2_KEY);
            return List.of();
        }

        try {
            String json = Files.readString(file);
            DashboardUsStock[] stocks =
                    objectMapper.readValue(json, DashboardUsStock[].class);

            return stocks == null ? List.of() : Arrays.asList(stocks);

        } catch (Exception e) {
            throw new RuntimeException("Failed to read US dashboard from R2", e);

        } finally {
            try {
                Files.deleteIfExists(file);
            } catch (IOException e) {
                log.warn("Could not delete temporary US dashboard file: {}", file, e);
            }
        }
    }

}
