package com.billsnoop.model;

import java.util.List;

/** Line-by-line recalculation of what a bill should cost under the tariff. */
public record ChargeBreakdown(List<ChargeLine> lines, double total) {

    /** One line of the calculation, e.g. "Slab 2: 200 units x Rs. 6.50". */
    public record ChargeLine(String label, String detail, double amount) {
    }
}
