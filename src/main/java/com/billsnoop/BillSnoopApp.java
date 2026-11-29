package com.billsnoop;

import com.billsnoop.service.WebServer;
import com.billsnoop.util.DatabaseManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

/**
 * Application entry point: boots the embedded web server that hosts the frontend and the REST API.
 * The port defaults to 8080 and can be changed with the PORT environment variable.
 */
public class BillSnoopApp {
    private static final Logger logger = LoggerFactory.getLogger(BillSnoopApp.class);

    public static void main(String[] args) {
        int port = 8080;
        String configured = System.getenv("PORT");
        if (configured != null && !configured.isBlank()) {
            try {
                port = Integer.parseInt(configured.trim());
            } catch (NumberFormatException e) {
                logger.error("PORT must be a number, got '{}'", configured);
                System.exit(2);
            }
        }

        WebServer server = new WebServer(port, new File("sample_bills"));
        try {
            server.start();
        } catch (Exception e) {
            logger.error("Failed to launch BillSnoop", e);
            DatabaseManager.shutdown();
            System.exit(1);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop();
            DatabaseManager.shutdown();
        }));

        System.out.println("=========================================================");
        System.out.println("   BillSnoop is running: http://localhost:" + server.getPort());
        System.out.println("   Press Ctrl+C to stop.");
        System.out.println("=========================================================");
    }
}
