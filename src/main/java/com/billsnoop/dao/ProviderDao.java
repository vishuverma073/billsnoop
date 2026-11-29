package com.billsnoop.dao;

import com.billsnoop.model.Provider;
import com.billsnoop.util.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

/** JDBC access to utility providers. */
public class ProviderDao {

    public Optional<Provider> findById(int id) throws SQLException {
        return findOne("SELECT * FROM providers WHERE id = ?", id);
    }

    /** The provider a parsed bill of the given utility type is audited against. */
    public Optional<Provider> findByUtilityType(String utilityType) throws SQLException {
        return findOne("SELECT * FROM providers WHERE utility_type = ? ORDER BY id LIMIT 1", utilityType);
    }

    private Optional<Provider> findOne(String sql, Object param) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setObject(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Provider(rs.getInt("id"), rs.getString("name"),
                        rs.getString("utility_type"), rs.getString("customer_care_email"),
                        rs.getString("state_jurisdiction")));
            }
        }
    }
}
