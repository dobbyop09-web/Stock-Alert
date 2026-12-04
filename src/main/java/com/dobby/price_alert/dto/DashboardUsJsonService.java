package com.dobby.price_alert.service;

import com.dobby.price_alert.dto.DashboardUsStock;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
}