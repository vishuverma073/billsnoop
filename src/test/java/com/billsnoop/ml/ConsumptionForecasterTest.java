package com.billsnoop.ml;

import com.billsnoop.ml.ConsumptionForecaster.ForecastResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ConsumptionForecasterTest {
    private final ConsumptionForecaster forecaster = new ConsumptionForecaster();

    private static ConsumptionDataPoint point(int index, double units) {
        return new ConsumptionDataPoint(index, "m" + index, units, 25, 0);
    }

    @Test
    void perfectLinearTrendIsExtrapolated() {
        ForecastResult result = forecaster.forecastNextMonth(
                List.of(point(1, 100), point(2, 120), point(3, 140), point(4, 160)), units -> units * 5);
        assertEquals(5, result.targetMonthIndex());
        assertEquals(180.0, result.predictedUnits(), 0.001);
        assertEquals(900.0, result.predictedCost(), 0.001);
        assertEquals(100.0, result.rSquaredPercent(), 0.001);
        assertEquals(20.0, result.slopeTrendPerMonth(), 0.001);
    }

    @Test
    void skippedMonthKeepsItsGapInTheTrend() {
        // months 1, 2 and 4 on the line y = 10x: the next index is 5, not 4
        ForecastResult result = forecaster.forecastNextMonth(
                List.of(point(1, 10), point(2, 20), point(4, 40)), units -> units);
        assertEquals(5, result.targetMonthIndex());
        assertEquals(50.0, result.predictedUnits(), 0.001);
    }

    @Test
    void flatUsageReportsNoFitInsteadOfAMadeUpConfidence() {
        ForecastResult result = forecaster.forecastNextMonth(
                List.of(point(1, 200), point(2, 200), point(3, 200)), units -> units);
        assertEquals(200.0, result.predictedUnits(), 0.001);
        assertEquals(0.0, result.rSquaredPercent(), 0.001);
    }

    @Test
    void fallingTrendNeverPredictsNegativeUsage() {
        ForecastResult result = forecaster.forecastNextMonth(
                List.of(point(1, 90), point(2, 50), point(3, 10)), units -> units);
        assertEquals(0.0, result.predictedUnits(), 0.001);
    }

    @Test
    void tooFewPointsAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> forecaster.forecastNextMonth(List.of(point(1, 10), point(2, 20)), units -> units));
    }
}
