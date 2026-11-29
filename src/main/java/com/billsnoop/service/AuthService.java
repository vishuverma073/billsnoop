package com.billsnoop.service;

import com.billsnoop.dao.SessionDao;
import com.billsnoop.dao.UserDao;
import com.billsnoop.model.User;
import com.billsnoop.util.PasswordHasher;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;

/** Account registration, login and bearer-token sessions. */
public class AuthService {
    private static final Duration SESSION_LIFETIME = Duration.ofDays(7);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserDao userDao = new UserDao();
    private final SessionDao sessionDao = new SessionDao();

    /**
     * Creates an account.
     *
     * @throws IllegalArgumentException with a user-facing message if a field is invalid or the email is taken
     */
    public User register(String name, String email, String password, String address) throws SQLException {
        name = name == null ? "" : name.trim();
        email = email == null ? "" : email.trim().toLowerCase();
        address = address == null ? "" : address.trim();

        if (name.length() < 2 || name.length() > 50) {
            throw new IllegalArgumentException("Full name must be between 2 and 50 characters.");
        }
        if (!name.matches("^[a-zA-Z\\s.'-]+$")) {
            throw new IllegalArgumentException("Name may contain only letters, spaces, dots, apostrophes and hyphens.");
        }
        if (email.length() > 254 || !email.matches("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$")) {
            throw new IllegalArgumentException("Please provide a valid email address (e.g. name@domain.com).");
        }
        if (password == null || password.length() < 6 || password.length() > 128) {
            throw new IllegalArgumentException("Password must be between 6 and 128 characters long.");
        }
        if (address.length() > 100) {
            throw new IllegalArgumentException("Address must be at most 100 characters.");
        }
        if (userDao.findByEmail(email) != null) {
            throw new IllegalArgumentException("An account with this email already exists.");
        }
        return userDao.create(name, email, PasswordHasher.hash(password), address);
    }

    /** Returns the user when the email and password match an account, otherwise null. */
    public User login(String email, String password) throws SQLException {
        String hash = userDao.findPasswordHash(email);
        if (hash == null || !PasswordHasher.verify(password, hash)) {
            return null;
        }
        return userDao.findByEmail(email);
    }

    /** Starts a session and returns its token. The token itself is never stored. */
    public String createSession(int userId) throws SQLException {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessionDao.create(sha256(token), userId, System.currentTimeMillis() + SESSION_LIFETIME.toMillis());
        return token;
    }

    /** Returns the user a session token belongs to, or null if the token is unknown or expired. */
    public User resolveSession(String token) throws SQLException {
        if (token == null || token.isBlank()) {
            return null;
        }
        Integer userId = sessionDao.findUserId(sha256(token));
        if (userId == null) {
            return null;
        }
        return userDao.findById(userId);
    }

    public void endSession(String token) throws SQLException {
        if (token != null && !token.isBlank()) {
            sessionDao.delete(sha256(token));
        }
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
