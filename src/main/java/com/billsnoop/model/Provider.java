package com.billsnoop.model;

/** A utility company whose tariff slabs bills are audited against. */
public record Provider(int id, String name, String utilityType, String customerCareEmail, String jurisdiction) {
}
