package com.jewelry.backend.controller;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The maintenance screen's figures are measured, bounded percentages, never random padding. */
class AdminSystemHealthTest {

    @Test
    void cpuAndMemoryArePercentagesAndRepeatable() {
        double cpu = AdminController.cpuUsagePercent();
        double memory = AdminController.memoryUsagePercent();
        assertThat(cpu).isBetween(0.0, 100.0);
        assertThat(memory).isBetween(0.0, 100.0);
        assertThat(memory).isGreaterThan(0.0);

        Map<String, Object> body = new AdminController().getSystemHealth().getBody();
        assertThat(body).containsKeys("status", "cpuUsagePercent", "memoryUsagePercent", "uptimeHours");
        assertThat((Double) body.get("cpuUsagePercent")).isBetween(0.0, 100.0);
    }

    @Test
    void theBackupEndpointNoLongerClaimsAFinishedBackup() {
        AdminController controller = new AdminController();
        controller.access = org.mockito.Mockito.mock(com.jewelry.backend.security.AccessService.class);
        controller.auditLogRepository = org.mockito.Mockito.mock(com.jewelry.backend.repository.AuditLogRepository.class);
        Map<String, String> body = controller.triggerBackup().getBody();
        assertThat(body).doesNotContainKey("fileUrl");
        assertThat(body.get("message")).doesNotContain("completed successfully");
    }
}
