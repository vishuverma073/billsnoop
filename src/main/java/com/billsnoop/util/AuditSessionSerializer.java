package com.billsnoop.util;

import com.billsnoop.model.AuditSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;

/**
 * Utility for persisting and restoring AuditSession objects using
 * Java Object Serialization (ObjectOutputStream / ObjectInputStream).
 */
public class AuditSessionSerializer {
    private static final Logger logger = LoggerFactory.getLogger(AuditSessionSerializer.class);

    /**
     * Serializes an AuditSession object to a binary file on disk.
     *
     * @param session The session to serialize
     * @param targetFile Target file path
     * @throws IOException If writing fails
     */
    public static void saveSession(AuditSession session, File targetFile) throws IOException {
        if (targetFile.getParentFile() != null && !targetFile.getParentFile().exists()) {
            targetFile.getParentFile().mkdirs();
        }

        logger.info("Serializing AuditSession to binary file: {}", targetFile.getAbsolutePath());
        try (FileOutputStream fos = new FileOutputStream(targetFile);
             ObjectOutputStream oos = new ObjectOutputStream(fos)) {
            oos.writeObject(session);
            oos.flush();
            logger.info("AuditSession serialized successfully (Bytes: {})", targetFile.length());
        } catch (IOException e) {
            logger.error("Failed to serialize session", e);
            throw e;
        }
    }

    /**
     * Deserializes an AuditSession object from a binary file.
     *
     * @param sourceFile Source file path
     * @return Deserialized AuditSession object
     * @throws IOException If reading fails
     * @throws ClassNotFoundException If class structure mismatches
     */
    public static AuditSession loadSession(File sourceFile) throws IOException, ClassNotFoundException {
        if (!sourceFile.exists()) {
            throw new FileNotFoundException("Serialized session file does not exist: " + sourceFile.getAbsolutePath());
        }

        logger.info("Deserializing AuditSession from file: {}", sourceFile.getAbsolutePath());
        try (FileInputStream fis = new FileInputStream(sourceFile);
             ObjectInputStream ois = new ObjectInputStream(fis)) {
            Object obj = ois.readObject();
            if (obj instanceof AuditSession session) {
                logger.info("AuditSession deserialized successfully: {}", session);
                return session;
            } else {
                throw new IOException("Unexpected object type inside serialized stream: " + obj.getClass().getName());
            }
        } catch (IOException | ClassNotFoundException e) {
            logger.error("Failed to deserialize session file", e);
            throw e;
        }
    }
}
