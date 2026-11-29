package com.billsnoop.model;

/**
 * Custom exception thrown when no valid statutory tariff slabs
 * exist for a given provider or billing year.
 */
public class TariffSlabNotFoundException extends Exception {
    public TariffSlabNotFoundException(String message) {
        super(message);
    }

    public TariffSlabNotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
