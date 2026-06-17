package com.reviewtracker.exception;

/**
 * Thrown when reading or writing local cache, CSV, or summary files fails.
 */
public class StorageException extends RuntimeException {

    public StorageException(String message) {
        super(message);
    }

    public StorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
