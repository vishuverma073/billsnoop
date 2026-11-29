package com.billsnoop.ml;

import java.time.YearMonth;

/**
 * Approximate long-run mean monthly temperatures (Celsius) for the North Indian plains.
 * These are climate normals used to judge whether a usage surge is seasonal; they are not
 * live weather readings for the billing month.
 */
public final class SeasonalTemperatureProfile {
    private static final double[] MONTHLY_MEAN_CELSIUS =
            {13.0, 16.0, 21.5, 27.5, 32.0, 33.0, 31.0, 30.0, 29.0, 25.0, 19.0, 14.5};

    private SeasonalTemperatureProfile() {
    }

    public static double meanTemperature(YearMonth month) {
        return MONTHLY_MEAN_CELSIUS[month.getMonthValue() - 1];
    }
}
