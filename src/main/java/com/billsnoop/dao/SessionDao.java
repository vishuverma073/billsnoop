package com.billsnoop.dao;

import com.billsnoop.util.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.OptionalInt;

/** JDBC access to login sessions. Only a hash of each session token is stored. */
public class SessionDao {

    public void create(String tokenHash, int userId, long expiresAtMillis) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection()) {
            try (PreparedStatement purge = conn.prepareStatement("DELETE FROM sessions WHERE expires_at < ?")) {
                purge.setLong(1, System.currentTimeMillis());
                purge.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO sessions (token_hash, user_id, expires_at) VALUES (?, ?, ?)")) {
                ps.setString(1, tokenHash);
                ps.setInt(2, userId);
                ps.setLong(3, expiresAtMillis);
                ps.executeUpdate();
            }
        }
    }

    /** Returns the user a live (unexpired) session belongs to. */
    public OptionalInt findUserId(String tokenHash) throws SQLException {
        String sql = "SELECT user_id FROM sessions WHERE token_hash = ? AND expires_at > ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, tokenHash);
            ps.setLong(2, System.currentTimeMillis());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? OptionalInt.of(rs.getInt(1)) : OptionalInt.empty();
            }
        }
    }

    public void delete(String tokenHash) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM sessions WHERE token_hash = ?")) {
            ps.setString(1, tokenHash);
            ps.executeUpdate();
        }
    }
}
