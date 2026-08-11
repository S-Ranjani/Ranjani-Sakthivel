package com.company.invoiceagent.service;

import com.company.invoiceagent.config.FileStorageProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Base64;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FileStorageServiceTest {

    @Test
    void storeThenLoadRoundTripsTheOriginalBytes(@TempDir Path tempDir) {
        FileStorageProperties properties = new FileStorageProperties();
        properties.setDirectory(tempDir.toString());
        FileStorageService storage = new FileStorageService(properties);

        byte[] original = {1, 2, 3, 4, 5};
        String base64 = Base64.getEncoder().encodeToString(original);

        String path = storage.store(UUID.randomUUID(), "image/png", base64);
        byte[] loaded = storage.load(path);

        assertThat(loaded).isEqualTo(original);
    }

    @Test
    void storedFileNameUsesExtensionForKnownMimeType(@TempDir Path tempDir) {
        FileStorageProperties properties = new FileStorageProperties();
        properties.setDirectory(tempDir.toString());
        FileStorageService storage = new FileStorageService(properties);

        String path = storage.store(UUID.randomUUID(), "application/pdf", Base64.getEncoder().encodeToString(new byte[]{1}));

        assertThat(path).endsWith(".pdf");
    }

    @Test
    void unknownMimeTypeFallsBackToGenericExtension(@TempDir Path tempDir) {
        FileStorageProperties properties = new FileStorageProperties();
        properties.setDirectory(tempDir.toString());
        FileStorageService storage = new FileStorageService(properties);

        String path = storage.store(UUID.randomUUID(), "application/octet-stream", Base64.getEncoder().encodeToString(new byte[]{1}));

        assertThat(path).endsWith(".bin");
    }
}
