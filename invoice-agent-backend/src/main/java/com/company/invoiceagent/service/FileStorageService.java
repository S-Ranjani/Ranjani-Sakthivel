package com.company.invoiceagent.service;

import com.company.invoiceagent.config.FileStorageProperties;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

/**
 * Persists uploaded invoice files (image/PDF) to a local directory keyed by invoice id,
 * so only a file path, not the file content, is stored in the database.
 */
@Service
public class FileStorageService {
    private static final Map<String, String> EXTENSIONS_BY_MIME_TYPE = Map.of(
            "image/png", "png",
            "image/jpeg", "jpg",
            "image/webp", "webp",
            "application/pdf", "pdf");

    private final Path root;

    public FileStorageService(FileStorageProperties properties) {
        this.root = Path.of(properties.getDirectory());
        try {
            Files.createDirectories(root);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not create invoice file storage directory: " + root, ex);
        }
    }

    /**
     * Decodes base64-encoded file content and writes it to {@code {directory}/{id}.{ext}}.
     *
     * @param id invoice id used as the file's base name
     * @param mimeType MIME type used to determine the file extension
     * @param base64Data base64-encoded file content
     * @return the file name, relative to the storage directory, to store on
     *     {@code InvoiceRecord.storedFilePath}
     */
    public String store(UUID id, String mimeType, String base64Data) {
        byte[] bytes = Base64.getDecoder().decode(base64Data);
        String extension = EXTENSIONS_BY_MIME_TYPE.getOrDefault(mimeType, "bin");
        String fileName = id + "." + extension;
        Path target = root.resolve(fileName);
        try {
            Files.write(target, bytes);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not write invoice file: " + target, ex);
        }
        return fileName;
    }

    /**
     * Reads back the bytes of a file previously written by {@link #store}.
     *
     * @param storedFilePath file name relative to the storage directory
     * @return the file's raw bytes
     */
    public byte[] load(String storedFilePath) {
        Path source = root.resolve(storedFilePath);
        try {
            return Files.readAllBytes(source);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not read invoice file: " + source, ex);
        }
    }
}
