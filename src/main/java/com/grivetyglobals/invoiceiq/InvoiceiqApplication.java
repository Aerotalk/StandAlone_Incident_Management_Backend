package com.grivetyglobals.invoiceiq;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration;
import org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableAsync;

@SpringBootApplication(exclude = {
        RedisAutoConfiguration.class,
        RedisRepositoriesAutoConfiguration.class
})
@EnableAsync
@EnableCaching
@EnableJpaRepositories(basePackages = "com.grivetyglobals.invoiceiq.repository")
public class InvoiceiqApplication {

    public static void main(String[] args) {
        System.getenv().forEach((key, val) -> {
            if (val != null && val.startsWith("\"") && val.endsWith("\"") && val.length() > 1) {
                System.setProperty(key, val.substring(1, val.length() - 1));
            }
        });
        SpringApplication.run(InvoiceiqApplication.class, args);
    }
}
