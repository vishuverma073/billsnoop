package com.billsnoop.model;

/** A registered account. The password hash never leaves the persistence layer. */
public record User(int id, String name, String email, String address) {
}
