package com.reviewtracker.util;

import com.reviewtracker.exception.StorageException;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Appends CSV rows using Apache Commons CSV so quoting and escaping are handled correctly.
 * <p>
 * Review text often contains commas, quotes, and line breaks; a dedicated CSV library
 * avoids subtle formatting bugs from hand-built strings.
 */
public final class CsvAppender {

    /**
     * Appends rows to a CSV file, writing the header when the file does not exist yet.
     *
     * @param csvPath path to the CSV file (parent directories are created if needed)
     * @param headers column names written once for a new file
     * @param rows    one list of cell values per review row
     * @return number of rows appended
     */
    public int appendRows(Path csvPath, String[] headers, List<String[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }

        try {
            if (csvPath.getParent() != null) {
                Files.createDirectories(csvPath.getParent());
            }

            boolean exists = Files.exists(csvPath);
            CSVFormat format = exists
                    ? CSVFormat.DEFAULT
                    : CSVFormat.DEFAULT.builder().setHeader(headers).build();

            try (BufferedWriter writer = Files.newBufferedWriter(
                    csvPath,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND
            );
                 CSVPrinter printer = new CSVPrinter(writer, format)) {

                if (exists) {
                    for (String[] row : rows) {
                        printer.printRecord((Object[]) sanitizeRow(row));
                    }
                } else {
                    for (String[] row : rows) {
                        printer.printRecord((Object[]) sanitizeRow(row));
                    }
                }
            }

            return rows.size();
        } catch (IOException e) {
            throw new StorageException("Failed to append CSV rows to " + csvPath, e);
        }
    }

    /**
     * Replaces embedded newlines with spaces so spreadsheet tools render one row per review.
     */
    private String[] sanitizeRow(String[] row) {
        String[] sanitized = new String[row.length];
        for (int i = 0; i < row.length; i++) {
            String value = row[i] == null ? "" : row[i];
            sanitized[i] = value.replaceAll("[\\r\\n]+", " ").trim();
        }
        return sanitized;
    }
}
