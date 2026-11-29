package com.billsnoop.dao;

import com.billsnoop.model.AuditDiscrepancy;
import com.billsnoop.util.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** JDBC read access to stored audit results. They are written together with their bill by BillDao. */
public class AuditDiscrepancyDao {

    /** Returns the stored audit result of a bill, or null if there is none. */
    public AuditDiscrepancy findByBillId(int billId) throws SQLException {
        String sql = "SELECT * FROM audit_discrepancies WHERE bill_id = ? ORDER BY id DESC LIMIT 1";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new AuditDiscrepancy(rs.getInt("id"), rs.getInt("bill_id"),
                        rs.getDouble("expected_amount"), rs.getDouble("billed_amount"),
                        rs.getDouble("overcharge_amount"), rs.getString("discrepancy_reason"),
                        rs.getString("severity"));
            }
        }
    }
}
