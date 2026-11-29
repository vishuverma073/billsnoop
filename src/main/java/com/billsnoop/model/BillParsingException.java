package com.billsnoop.model;

/**
 * Custom exception thrown when PDF or image bill parsing fails.
 * Used in the file ingestion layer (Apache PDFBox parser).
 */
public class BillParsingException extends Exception {
    private final String filePath;

    public BillParsingException(String message, String filePath) {
        super(message);
        this.filePath = filePath;
    }

    public BillParsingException(String message, String filePath, Throwable cause) {
        super(message, cause);
        this.filePath = filePath;
    }

    public String getFilePath() {
        return filePath;
    }

    /** The reason alone, without the server-side file path; safe to show to API clients. */
    public String getUserMessage() {
        return super.getMessage();
    }

    @Override
    public String getMessage() {
        return super.getMessage() + " [File: " + filePath + "]";
    }
}
