package com.grivetyglobals.invoiceiq.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

import java.net.URI;

/**
 * Optional S3 object storage client. Active only when S3_ENABLED=true;
 * FileService automatically falls back to isolated local disk storage in sandbox mode.
 */
@Configuration
@ConditionalOnProperty(name = "cloud.s3.enabled", havingValue = "true")
public class S3Config {

    @Value("${cloud.s3.endpoint-url:}")
    private String endpointUrl;

    @Value("${cloud.s3.region:us-east-1}")
    private String region;

    @Value("${cloud.s3.access-key:}")
    private String accessKey;

    @Value("${cloud.s3.secret-key:}")
    private String secretKey;

    @Bean
    public S3Client s3Client() {
        var builder = S3Client.builder()
                .region(Region.of(region))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(accessKey, secretKey)))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(true)
                        .chunkedEncodingEnabled(false)
                        .build());

        if (endpointUrl != null && !endpointUrl.isBlank()) {
            builder.endpointOverride(URI.create(endpointUrl));
        }
        return builder.build();
    }
}
