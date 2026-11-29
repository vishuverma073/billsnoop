package com.billsnoop.ml;

import java.io.Serializable;
import java.util.List;

/**
 * Result model returned by the AnomalyDetector.
 * Encapsulates the detected anomaly status, statistical Z-Score,
 * percentage surge, and root-cause diagnostic suggestions.
 */
public class AnomalyReport implements Serializable {
    private static final long serialVersionUID = 1L;

    private boolean isAnomalous;
    private double currentUnits;
    private double meanHistoricalUnits;
    private double zScore;
    private double percentageSurge;
    private String severity; // NORMAL, MODERATE_SURGE, CRITICAL_SPIKE
    private List<String> diagnosticSuggestions;

    public AnomalyReport(boolean isAnomalous, double currentUnits, double meanHistoricalUnits,
                         double zScore, double percentageSurge, String severity,
                         List<String> diagnosticSuggestions) {
        this.isAnomalous = isAnomalous;
        this.currentUnits = currentUnits;
        this.meanHistoricalUnits = meanHistoricalUnits;
        this.zScore = zScore;
        this.percentageSurge = percentageSurge;
        this.severity = severity;
        this.diagnosticSuggestions = diagnosticSuggestions;
    }

    public boolean isAnomalous() { return isAnomalous; }
    public double getCurrentUnits() { return currentUnits; }
    public double getMeanHistoricalUnits() { return meanHistoricalUnits; }
    public double getZScore() { return zScore; }
    public double getPercentageSurge() { return percentageSurge; }
    public String getSeverity() { return severity; }
    public List<String> getDiagnosticSuggestions() { return diagnosticSuggestions; }

    @Override
    public String toString() {
        return String.format("AnomalyReport[%s | Surge: +%.1f%% | Z-Score: %.2f | Mean: %.1f -> Current: %.1f]",
                severity, percentageSurge, zScore, meanHistoricalUnits, currentUnits);
    }
}
