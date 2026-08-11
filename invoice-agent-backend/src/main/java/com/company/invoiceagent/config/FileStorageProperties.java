package com.company.invoiceagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties bound to the {@code invoice.storage.*} prefix, defining
 * where uploaded invoice files are persisted on disk.
 */
@Data
@ConfigurationProperties("invoice.storage")
public class FileStorageProperties {
    private String directory = "./data/invoice-files";
}
