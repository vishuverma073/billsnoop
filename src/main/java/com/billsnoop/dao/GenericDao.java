package com.billsnoop.dao;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/**
 * Generic Data Access Object (DAO) Interface fulfilling the DAO Design Pattern
 * and demonstrating Java Generics.
 *
 * @param <T>  The domain entity type
 * @param <ID> The primary key identifier type (e.g., Integer, Long)
 */
public interface GenericDao<T, ID> {
    
    /**
     * Retrieve an entity by its unique ID.
     */
    Optional<T> findById(ID id) throws SQLException;

    /**
     * Retrieve all entities of type T.
     */
    List<T> findAll() throws SQLException;

    /**
     * Persist a new entity into the database.
     * @return The generated ID or the persisted entity.
     */
    T save(T entity) throws SQLException;

    /**
     * Update an existing entity.
     */
    void update(T entity) throws SQLException;

    /**
     * Delete an entity by its ID.
     */
    boolean deleteById(ID id) throws SQLException;
}
