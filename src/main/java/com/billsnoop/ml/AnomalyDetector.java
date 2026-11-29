package com.billsnoop.ml;

import org.apache.commons.math3.stat.descriptive.DescriptiveStatistics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Anomaly Detection Engine using Statistical Z-Score and Weather Sensitivity Analysis.
 * Flags abnormal spikes in consumption that cannot be justified by temperature changes.
 */
public class AnomalyDetector {
    private static final Logger logger = LoggerFactory.getLogger(AnomalyDetector.class);

    // Thresholds: Z-Score > 2.0 corresponds to the 97.7th percentile of abnormal variance
    private static final double Z_SCORE_WARNING_THRESHOLD = 1.75;
    private static final double Z_SCORE_CRITICAL_THRESHOLD = 2.50;

    /**
     * Evaluates a current consumption reading against historical usage patterns.
     *
     * @param history List of prior historical data points (minimum 3 required)
     * @param current The latest data point to evaluate
     * @return AnomalyReport with statistical metrics and root-cause analysis
     */
    public AnomalyReport detectAnomaly(List<ConsumptionDataPoint> history, ConsumptionDataPoint current) {
        if (history == null || history.size() < 3) {
            logger.warn("Insufficient historical data points ({} provided, minimum 3 needed). Skipping anomaly check.",
                    history != null ? history.size() : 0);
            return new AnomalyReport(false, current.getUnitsConsumed(), current.getUnitsConsumed(), 0.0, 0.0, "NORMAL", List.of("Insufficient history for baseline."));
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

        // Calculate Z-Score: (X - μ) / σ
        double zScore = (stdDev > 0.001) ? (current.getUnitsConsumed() - mean) / stdDev : 0.0;
        double percentageSurge = ((current.getUnitsConsumed() - mean) / mean) * 100.0;

        boolean isAnomalous = zScore >= Z_SCORE_WARNING_THRESHOLD;
        String severity = "NORMAL";
        List<String> diagnostics = new ArrayList<>();

        if (zScore >= Z_SCORE_CRITICAL_THRESHOLD) {
            severity = "CRITICAL_SPIKE";
        } else if (zScore >= Z_SCORE_WARNING_THRESHOLD) {
            severity = "MODERATE_SURGE";
        }

        if (isAnomalous) {
            diagnostics.add(String.format("Usage surged +%.1f%% above the 6-month baseline (Mean: %.1f, Current: %.1f units).",
                    percentageSurge, mean, current.getUnitsConsumed()));

            // Weather sensitivity check: did temperature change justify the surge?
            double tempDelta = current.getMeanTemperature() - meanHistoricalTemp;
            if (Math.abs(tempDelta) < 3.0) {
                diagnostics.add("Weather anomaly ruled out: Ambient temperature remained steady (Δ " + String.format("%.1f", tempDelta) + "°C).");
                diagnostics.add("Likely cause: Uncalibrated utility meter, continuous water heater element cycling, or major appliance failure.");
            } else if (tempDelta >= 3.0) {
                diagnostics.add("Elevated seasonal temperatures detected (+ " + String.format("%.1f", tempDelta) + "°C); portion of surge likely attributable to AC cooling load.");
            } else if (tempDelta <= -3.0) {
                diagnostics.add("Significant drop in temperature (- " + String.format("%.1f", Math.abs(tempDelta)) + "°C); portion of surge attributable to resistive space heating.");
            }
        } else {
            diagnostics.add("Consumption is within normal statistical baseline variance (Z-Score: " + String.format("%.2f", zScore) + ").");
        }

        AnomalyReport report = new AnomalyReport(
                isAnomalous,
                current.getUnitsConsumed(),
                Math.round(mean * 10.0) / 10.0,
                Math.round(zScore * 100.0) / 100.0,
                Math.round(percentageSurge * 10.0) / 10.0,
                severity,
                diagnostics
        );

        logger.info("Anomaly detection completed: {}", report);
        return report;
    }
}
