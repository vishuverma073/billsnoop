package com.billsnoop;

import com.billsnoop.service.WebServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Main Application Entry Point for BillSnoop.
 * Boots the embedded HTTP Web Server hosting the HTML/CSS/JS frontend and REST APIs.
 */
public class BillSnoopApp {
    private static final Logger logger = LoggerFactory.getLogger(BillSnoopApp.class);

    public static void main(String[] args) {
        try {
            logger.info("Initializing BillSnoop Web Application Engine...");
            WebServer server = new WebServer();
            server.start();

            System.out.println("=========================================================");
            System.out.println("   BillSnoop Web Application is LIVE & RUNNING!          ");
            System.out.println("   Open in your browser: http://localhost:8080           ");
            System.out.println("   (Press Ctrl+C or Stop in IntelliJ to terminate)       ");
            System.out.println("=========================================================");
        } catch (Exception e) {
            logger.error("Failed to launch BillSnoop application", e);
        }
    }
}
