package com.billsnoop.ml;

import org.apache.commons.math3.stat.descriptive.DescriptiveStatistics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Statistical anomaly detection: a Z-score of the latest consumption against the user's history,
 * followed by a check of whether the season explains the surge.
 */
public class AnomalyDetector {
    private static final Logger logger = LoggerFactory.getLogger(AnomalyDetector.class);

    /** Minimum number of earlier bills needed for a meaningful baseline. */
    public static final int MIN_HISTORY = 3;

    private static final double Z_SCORE_WARNING_THRESHOLD = 1.75;
    private static final double Z_SCORE_CRITICAL_THRESHOLD = 2.50;
    private static final double TEMPERATURE_SHIFT = 3.0;    // degrees C that count as a seasonal change
    private static final double COOLING_ABOVE = 26.0;       // air conditioning is plausible above this
    private static final double HEATING_BELOW = 16.0;       // space heating is plausible below this

    /**
     * Evaluates the current reading against earlier readings.
     *
     * @param history earlier data points (at least {@link #MIN_HISTORY})
     * @param current the latest data point
     */
    public AnomalyReport detectAnomaly(List<ConsumptionDataPoint> history, ConsumptionDataPoint current) {
        if (history == null || history.size() < MIN_HISTORY) {
            return new AnomalyReport(false, current.getUnitsConsumed(), current.getUnitsConsumed(), 0.0, 0.0,
                    "NORMAL", List.of("Insufficient history for a baseline."));
        }

        DescriptiveStatistics stats = new DescriptiveStatistics();
        double tempSum = 0.0;
        for (ConsumptionDataPoint dp : history) {
            stats.addValue(dp.getUnitsConsumed());
            tempSum += dp.getMeanTemperature();
        }

        double mean = stats.getMean();
        double stdDev = stats.getStandardDeviation();
        double meanHistoricalTemp = tempSum / history.size();
        double difference = current.getUnitsConsumed() - mean;

        // Z-score: (x - mean) / standard deviation. A flat history has no spread, so any
        // real jump from it is treated as off the scale.
        double zScore;
        if (stdDev > 0.001) {
            zScore = difference / stdDev;
        } else {
            zScore = Math.abs(difference) < 0.001 ? 0.0 : Math.signum(difference) * 99.0;
        }
        double percentageSurge = mean > 0 ? (difference / mean) * 100.0 : 0.0;

        String severity = "NORMAL";
        if (zScore >= Z_SCORE_CRITICAL_THRESHOLD) {
            severity = "CRITICAL_SPIKE";
        } else if (zScore >= Z_SCORE_WARNING_THRESHOLD) {
            severity = "MODERATE_SURGE";
        }
        boolean isAnomalous = !"NORMAL".equals(severity);

        List<String> diagnostics = new ArrayList<>();
        if (isAnomalous) {
            diagnostics.add(String.format("Usage is %.1f%% above the baseline of the previous %d bills (mean %.1f, current %.1f units).",
                    percentageSurge, history.size(), mean, current.getUnitsConsumed()));

            double tempDelta = current.getMeanTemperature() - meanHistoricalTemp;
            if (tempDelta >= TEMPERATURE_SHIFT && current.getMeanTemperature() >= COOLING_ABOVE) {
                diagnostics.add(String.format("This month is typically %.1f°C warmer than the baseline months; part of the surge is likely cooling load.", tempDelta));
            } else if (tempDelta <= -TEMPERATURE_SHIFT && current.getMeanTemperature() <= HEATING_BELOW) {
                diagnostics.add(String.format("This month is typically %.1f°C colder than the baseline months; part of the surge is likely heating load.", Math.abs(tempDelta)));
            } else {
                diagnostics.add(String.format("Season does not explain the surge (typical temperature %.1f°C against a baseline of %.1f°C).",
                        current.getMeanTemperature(), meanHistoricalTemp));
                diagnostics.add("Possible causes: a faulty or miscalibrated meter, an estimated reading, or an appliance running continuously.");
            }
        } else {
            diagnostics.add(String.format("Consumption is within the normal range of the previous %d bills (Z-score %.2f).",
                    history.size(), zScore));
        }

        AnomalyReport report = new AnomalyReport(isAnomalous, current.getUnitsConsumed(),
                Math.round(mean * 10.0) / 10.0, Math.round(zScore * 100.0) / 100.0,
                Math.round(percentageSurge * 10.0) / 10.0, severity, diagnostics);
        logger.info("Anomaly detection completed: {}", report);
        return report;
    }
}
