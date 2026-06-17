package com.reviewtracker.util;

import com.reviewtracker.config.RuntimePaths;
import com.reviewtracker.exception.StorageException;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Writes timestamped summary text files into {@link RuntimePaths#SUMMARY_DIR}.
 */
public final class SummaryWriter {

    private static final DateTimeFormatter STAMP_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");

    /**
     * Saves summary content and returns the file path that was written.
     *
     * @param prefix filename prefix, e.g. {@link RuntimePaths#GOOGLE_SUMMARY_PREFIX}
     */
    public String save(String prefix, String content) {
        try {
            Path summaryDir = Path.of(RuntimePaths.SUMMARY_DIR);
            Files.createDirectories(summaryDir);

            String stamp = LocalDateTime.now().format(STAMP_FORMAT);
            Path file = summaryDir.resolve(prefix + stamp + ".txt");

            try (PrintWriter writer = new PrintWriter(file.toFile(), StandardCharsets.UTF_8)) {
                writer.println(content);
            }

            return file.toString();
        } catch (IOException e) {
            throw new StorageException("Failed to write summary file", e);
        }
    }
}
