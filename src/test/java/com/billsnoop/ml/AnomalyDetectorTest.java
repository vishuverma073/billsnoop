package com.billsnoop.ml;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AnomalyDetectorTest {
    private final AnomalyDetector detector = new AnomalyDetector();

    private static List<ConsumptionDataPoint> history(double temperature, double... units) {
        List<ConsumptionDataPoint> points = new ArrayList<>();
        for (int i = 0; i < units.length; i++) {
            points.add(new ConsumptionDataPoint(i + 1, "m" + i, units[i], temperature, 0));
        }
        return points;
    }

    @Test
    void spikeWithSteadyWeatherIsCritical() {
        AnomalyReport report = detector.detectAnomaly(history(25, 280, 295, 320, 340, 330),
                new ConsumptionDataPoint(6, "now", 412, 25, 0));
        assertTrue(report.isAnomalous());
        assertEquals("CRITICAL_SPIKE", report.getSeverity());
        assertEquals(313.0, report.getMeanHistoricalUnits(), 0.001);
        assertEquals(31.6, report.getPercentageSurge(), 0.05);
        assertTrue(report.getDiagnosticSuggestions().stream().anyMatch(s -> s.contains("Season does not explain")));
    }

    @Test
    void hotterMonthIsAttributedToCooling() {
        AnomalyReport report = detector.detectAnomaly(history(22, 280, 295, 320, 340, 330),
                new ConsumptionDataPoint(6, "now", 412, 32, 0));
        assertTrue(report.getDiagnosticSuggestions().stream().anyMatch(s -> s.contains("cooling load")));
    }

    @Test
    void usageWithinRangeIsNormal() {
        AnomalyReport report = detector.detectAnomaly(history(25, 280, 295, 320, 340, 330),
                new ConsumptionDataPoint(6, "now", 325, 25, 0));
        assertFalse(report.isAnomalous());
        assertEquals("NORMAL", report.getSeverity());
    }

    @Test
    void dropInUsageIsNotAnAnomaly() {
        AnomalyReport report = detector.detectAnomaly(history(25, 280, 295, 320, 340, 330),
                new ConsumptionDataPoint(6, "now", 150, 25, 0));
        assertFalse(report.isAnomalous());
    }

    @Test
    void jumpFromPerfectlyFlatHistoryIsFlagged() {
        AnomalyReport report = detector.detectAnomaly(history(25, 300, 300, 300),
                new ConsumptionDataPoint(4, "now", 450, 25, 0));
        assertTrue(report.isAnomalous());
    }

    @Test
    void tooLittleHistoryIsNeverAnomalous() {
        AnomalyReport report = detector.detectAnomaly(history(25, 100, 110),
                new ConsumptionDataPoint(3, "now", 900, 25, 0));
        assertFalse(report.isAnomalous());
    }
}
