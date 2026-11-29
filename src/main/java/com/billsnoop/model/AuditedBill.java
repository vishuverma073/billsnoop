package com.billsnoop.model;

/** A bill together with the audit result computed for it and the provider it belongs to. */
public record AuditedBill(UtilityBill bill, AuditDiscrepancy discrepancy, Provider provider) {
}
