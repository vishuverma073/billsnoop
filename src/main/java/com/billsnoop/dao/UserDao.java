package com.billsnoop.dao;

import com.billsnoop.model.User;
import com.billsnoop.util.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

/** JDBC access to user accounts and their password hashes. */
public class UserDao {

    public Optional<User> findById(int id) throws SQLException {
        return findOne("SELECT id, name, email, address FROM users WHERE id = ?", id);
    }

    public Optional<User> findByEmail(String email) throws SQLException {
        return findOne("SELECT id, name, email, address FROM users WHERE email = ?", normalize(email));
    }

    /** Returns the stored password hash for an email, if the account exists. */
    public Optional<String> findPasswordHash(String email) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("SELECT password_hash FROM users WHERE email = ?")) {
            ps.setString(1, normalize(email));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty();
            }
        }
    }

    public User create(String name, String email, String passwordHash, String address) throws SQLException {
        String sql = "INSERT INTO users (name, email, password_hash, address) VALUES (?, ?, ?, ?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, name);
            ps.setString(2, normalize(email));
            ps.setString(3, passwordHash);
            ps.setString(4, address);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return new User(keys.getInt(1), name, normalize(email), address);
            }
        }
    }

    private Optional<User> findOne(String sql, Object param) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new User(rs.getInt("id"), rs.getString("name"),
                        rs.getString("email"), rs.getString("address")));
            }
        }
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase();
    }
}
