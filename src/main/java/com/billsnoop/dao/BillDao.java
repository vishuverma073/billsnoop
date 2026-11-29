package com.billsnoop.dao;

import com.billsnoop.model.AuditDiscrepancy;
import com.billsnoop.model.UtilityBill;
import com.billsnoop.util.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JDBC implementation of GenericDao for utility bills.
 * The concrete subclass (ElectricityBill / WaterBill) is chosen from the provider's utility type.
 */
public class BillDao implements GenericDao<UtilityBill, Integer> {
    private static final String SELECT =
            "SELECT b.*, p.utility_type FROM bills b JOIN providers p ON p.id = b.provider_id ";

    @Override
    public Optional<UtilityBill> findById(Integer id) throws SQLException {
        List<UtilityBill> found = query(SELECT + "WHERE b.id = ?", id);
        return found.isEmpty() ? Optional.empty() : Optional.of(found.get(0));
    }

    @Override
    public List<UtilityBill> findAll() throws SQLException {
        return query(SELECT + "ORDER BY b.billing_month, b.id");
    }

    /** All bills of one user, oldest billing month first. */
    public List<UtilityBill> findByUserId(int userId) throws SQLException {
        return query(SELECT + "WHERE b.user_id = ? ORDER BY b.billing_month, b.id", userId);
    }

    @Override
    public UtilityBill save(UtilityBill bill) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection()) {
            insertBill(conn, bill);
        }
        return bill;
    }

    /**
     * Stores a bill and its audit result in one transaction. A bill the user already has for the
     * same account and billing month is replaced, so re-uploading a statement never duplicates it.
     */
    public void saveAudit(UtilityBill bill, AuditDiscrepancy discrepancy) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement del = conn.prepareStatement(
                        "DELETE FROM bills WHERE user_id = ? AND account_number = ? AND billing_month = ?")) {
                    del.setInt(1, bill.getUserId());
                    del.setString(2, bill.getAccountNumber());
                    del.setString(3, bill.getBillingMonth());
                    del.executeUpdate();
                }
                insertBill(conn, bill);
                discrepancy.setBillId(bill.getId());
                String sql = "INSERT INTO audit_discrepancies (bill_id, expected_amount, billed_amount, "
                        + "overcharge_amount, discrepancy_reason, severity) VALUES (?, ?, ?, ?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, discrepancy.getBillId());
                    ps.setDouble(2, discrepancy.getExpectedAmount());
                    ps.setDouble(3, discrepancy.getBilledAmount());
                    ps.setDouble(4, discrepancy.getOverchargeAmount());
                    ps.setString(5, discrepancy.getDiscrepancyReason());
                    ps.setString(6, discrepancy.getSeverity());
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (keys.next()) {
                            discrepancy.setId(keys.getInt(1));
                        }
                    }
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    @Override
    public void update(UtilityBill bill) throws SQLException {
        String sql = "UPDATE bills SET account_number = ?, billing_month = ?, billing_days = ?, "
                + "units_consumed = ?, billed_amount = ?, status = ? WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, bill.getAccountNumber());
            ps.setString(2, bill.getBillingMonth());
            ps.setInt(3, bill.getBillingDays());
            ps.setDouble(4, bill.getUnitsConsumed());
            ps.setDouble(5, bill.getBilledAmount());
            ps.setString(6, bill.getStatus());
            ps.setInt(7, bill.getId());
            ps.executeUpdate();
        }
    }

    @Override
    public boolean deleteById(Integer id) throws SQLException {
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement("DELETE FROM bills WHERE id = ?")) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        }
    }

    private void insertBill(Connection conn, UtilityBill bill) throws SQLException {
        String sql = "INSERT INTO bills (user_id, provider_id, account_number, billing_month, billing_days, "
                + "units_consumed, billed_amount, status) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, bill.getUserId());
            ps.setInt(2, bill.getProviderId());
            ps.setString(3, bill.getAccountNumber());
            ps.setString(4, bill.getBillingMonth());
            ps.setInt(5, bill.getBillingDays());
            ps.setDouble(6, bill.getUnitsConsumed());
            ps.setDouble(7, bill.getBilledAmount());
            ps.setString(8, bill.getStatus());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) {
                    bill.setId(keys.getInt(1));
                }
            }
        }
    }

    private List<UtilityBill> query(String sql, Object... params) throws SQLException {
        List<UtilityBill> bills = new ArrayList<>();
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UtilityBill bill = UtilityBill.ofType(rs.getString("utility_type"));
                    bill.setId(rs.getInt("id"));
                    bill.setUserId(rs.getInt("user_id"));
                    bill.setProviderId(rs.getInt("provider_id"));
                    bill.setAccountNumber(rs.getString("account_number"));
                    bill.setBillingMonth(rs.getString("billing_month"));
                    bill.setBillingDays(rs.getInt("billing_days"));
                    bill.setUnitsConsumed(rs.getDouble("units_consumed"));
                    bill.setBilledAmount(rs.getDouble("billed_amount"));
                    bill.setStatus(rs.getString("status"));
                    bills.add(bill);
                }
            }
        }
        return bills;
    }
}
