package com.billsnoop.ml;

import org.apache.commons.math3.stat.regression.SimpleRegression;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Serializable;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

/**
 * Time-series forecast using Ordinary Least Squares linear regression (Apache Commons Math).
 * Predicts the next month's consumption from the trend of earlier months.
 */
public class ConsumptionForecaster {
    private static final Logger logger = LoggerFactory.getLogger(ConsumptionForecaster.class);

    /** Minimum number of bills before a trend line means anything. */
    public static final int MIN_HISTORY = 3;

    public record ForecastResult(
            int targetMonthIndex,
            double predictedUnits,
            double predictedCost,
            double rSquaredPercent,
            double slopeTrendPerMonth
    ) implements Serializable {}

    /**
     * Fits units against the month index and extrapolates one month past the last point.
     *
     * @param history   sequential data points, oldest first
     * @param costModel converts predicted units into a bill amount (the tariff calculation)
     */
    public ForecastResult forecastNextMonth(List<ConsumptionDataPoint> history, DoubleUnaryOperator costModel) {
        if (history == null || history.size() < MIN_HISTORY) {
            throw new IllegalArgumentException("At least " + MIN_HISTORY + " historical consumption points are required.");
        }

        SimpleRegression regression = new SimpleRegression(true);
        for (ConsumptionDataPoint point : history) {
            regression.addData(point.getTimeIndex(), point.getUnitsConsumed());
        }

        int nextIndex = history.get(history.size() - 1).getTimeIndex() + 1;
        double predictedUnits = Math.max(0.0, Math.round(regression.predict(nextIndex) * 10.0) / 10.0);
        double predictedCost = Math.round(costModel.applyAsDouble(predictedUnits) * 100.0) / 100.0;

        // R-squared is undefined when every month has the same usage; report that as no fit.
        double rSquared = regression.getRSquare();
        if (Double.isNaN(rSquared) || rSquared < 0) {
            rSquared = 0.0;
        }

        ForecastResult result = new ForecastResult(nextIndex, predictedUnits, predictedCost,
                Math.round(rSquared * 1000.0) / 10.0, Math.round(regression.getSlope() * 100.0) / 100.0);
        logger.info("Forecast for month #{}: units={}, cost=Rs. {}, R²={}%",
                nextIndex, predictedUnits, predictedCost, result.rSquaredPercent());
        return result;
    }
}
