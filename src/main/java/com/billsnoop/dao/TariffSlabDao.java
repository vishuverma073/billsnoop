package com.billsnoop.dao;

import com.billsnoop.model.TariffSlab;
import com.billsnoop.util.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Concrete JDBC implementation of GenericDao for TariffSlab entities.
 */
public class TariffSlabDao implements GenericDao<TariffSlab, Integer> {
    private static final Logger logger = LoggerFactory.getLogger(TariffSlabDao.class);

    @Override
    public Optional<TariffSlab> findById(Integer id) throws SQLException {
        String sql = "SELECT * FROM tariff_slabs WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapResultSet(rs));
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public List<TariffSlab> findAll() throws SQLException {
        List<TariffSlab> list = new ArrayList<>();
        String sql = "SELECT * FROM tariff_slabs ORDER BY provider_id, min_units ASC";
        try (Connection conn = DatabaseManager.getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                list.add(mapResultSet(rs));
            }
        }
        return list;
    }

    public List<TariffSlab> findByProviderId(int providerId) throws SQLException {
        List<TariffSlab> list = new ArrayList<>();
        String sql = "SELECT * FROM tariff_slabs WHERE provider_id = ? ORDER BY min_units ASC";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, providerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapResultSet(rs));
                }
            }
        }
        return list;
    }

    @Override
    public TariffSlab save(TariffSlab entity) throws SQLException {
        String sql = "INSERT INTO tariff_slabs (provider_id, tier_name, min_units, max_units, rate_per_unit, effective_year) VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, entity.getProviderId());
            ps.setString(2, entity.getTierName());
            ps.setDouble(3, entity.getMinUnits());
            ps.setDouble(4, entity.getMaxUnits());
            ps.setDouble(5, entity.getRatePerUnit());
            ps.setInt(6, entity.getEffectiveYear());
            ps.executeUpdate();

            try (ResultSet generatedKeys = ps.getGeneratedKeys()) {
                if (generatedKeys.next()) {
                    entity.setId(generatedKeys.getInt(1));
                }
            }
        }
        return entity;
    }

    @Override
    public void update(TariffSlab entity) throws SQLException {
        String sql = "UPDATE tariff_slabs SET tier_name = ?, min_units = ?, max_units = ?, rate_per_unit = ?, effective_year = ? WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, entity.getTierName());
            ps.setDouble(2, entity.getMinUnits());
            ps.setDouble(3, entity.getMaxUnits());
            ps.setDouble(4, entity.getRatePerUnit());
            ps.setInt(5, entity.getEffectiveYear());
            ps.setInt(6, entity.getId());
            ps.executeUpdate();
        }
    }

    @Override
    public boolean deleteById(Integer id) throws SQLException {
        String sql = "DELETE FROM tariff_slabs WHERE id = ?";
        try (Connection conn = DatabaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            return ps.executeUpdate() > 0;
        }
    }

    private TariffSlab mapResultSet(ResultSet rs) throws SQLException {
        return new TariffSlab(
            rs.getInt("id"),
            rs.getInt("provider_id"),
            rs.getString("tier_name"),
            rs.getDouble("min_units"),
            rs.getDouble("max_units"),
            rs.getDouble("rate_per_unit"),
            rs.getInt("effective_year")
        );
    }
}
