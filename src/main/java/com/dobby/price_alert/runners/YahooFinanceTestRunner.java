
package com.dobby.price_alert.runners;

import com.dobby.price_alert.dto.YahooStockData;
import com.dobby.price_alert.service.YahooFinanceService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
public class YahooFinanceTestRunner implements CommandLineRunner {

    private final YahooFinanceService yahooFinanceService;

    public YahooFinanceTestRunner(YahooFinanceService yahooFinanceService) {
        this.yahooFinanceService = yahooFinanceService;
    }

    @Override
    public void run(String... args) {

//        YahooStockData data = yahooFinanceService.getStockData("AAPL");
//
//        System.out.println("Yahoo Finance Test");
//        System.out.println("------------------");
//        System.out.println("Symbol        : " + data.symbol());
//        System.out.println("Current Price : " + data.currentPrice());
//        System.out.println("Low           : " + data.low());
//        System.out.println("Close         : " + data.close());
    }
}
