package com.billsnoop.util;

import com.billsnoop.model.AuditDiscrepancy;
import com.billsnoop.model.AuditSession;
import com.billsnoop.model.ElectricityBill;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AuditSessionSerializerTest {

    @Test
    void sessionSurvivesASaveAndLoadRoundTrip(@TempDir Path dir) throws Exception {
        AuditSession session = new AuditSession("September audit");
        session.addAuditResult(
                new ElectricityBill(7, 1, 1, "ACC-1", "2026-09", 30, 412, 3541.00, 0.20, 50.00),
                new AuditDiscrepancy(null, 7, 3000.67, 3541.00, 540.33, "Overcharged", "CRITICAL"));

        File file = dir.resolve("sessions/audit.ser").toFile();
        AuditSessionSerializer.saveSession(session, file);
        AuditSession loaded = AuditSessionSerializer.loadSession(file);

        assertEquals("September audit", loaded.getSessionTitle());
        assertEquals(1, loaded.getAuditedBills().size());
        assertEquals("ELECTRICITY", loaded.getAuditedBills().get(0).getUtilityType());
        assertEquals(540.33, loaded.getTotalOverchargesDetected(), 0.001);
    }
}
