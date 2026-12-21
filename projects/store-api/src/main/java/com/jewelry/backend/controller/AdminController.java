package com.jewelry.backend.controller;

import com.jewelry.backend.dto.UserDTO;
import com.jewelry.backend.entity.User;
import com.jewelry.backend.entity.Order;
import com.jewelry.backend.entity.GlobalSetting;
import com.jewelry.backend.entity.AuditLog;
import com.jewelry.backend.mapper.EntityMapper;
import com.jewelry.backend.repository.UserRepository;
import com.jewelry.backend.repository.OrderRepository;
import com.jewelry.backend.repository.RFQRepository;
import com.jewelry.backend.repository.GlobalSettingRepository;
import com.jewelry.backend.repository.AuditLogRepository;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {

    @Autowired
    com.jewelry.backend.security.AccessService access;

    @Autowired
    UserRepository userRepository;

    @Autowired
    OrderRepository orderRepository;

    @Autowired
    RFQRepository rfqRepository;

    @Autowired
    GlobalSettingRepository globalSettingRepository;

    @Autowired
    AuditLogRepository auditLogRepository;

    @Autowired
    EntityMapper entityMapper;


    @Autowired
    com.jewelry.backend.service.UserService userService;

    @GetMapping("/users")
    @PreAuthorize("@access.has('customers.read')")
    @Operation(summary = "Get all users with CRM stats")
    public ResponseEntity<Page<UserDTO>> getAllUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Page<User> users = userRepository.findAll(PageRequest.of(page, size));
        // Spend and tier for the whole page in two grouped queries rather
        // than two per customer.
        List<java.util.UUID> ids = users.getContent().stream().map(User::getId).toList();
        Map<java.util.UUID, BigDecimal> spend = new java.util.HashMap<>();
        Map<java.util.UUID, String> tiers = Map.of();
        if (!ids.isEmpty()) {
            for (Object[] row : orderRepository.sumTotalByUserIdsAndStatusIn(ids, List.of("COMPLETED", "DELIVERED"))) {
                spend.put((java.util.UUID) row[0], (BigDecimal) row[1]);
            }
            tiers = userService.tiersOf(ids);
        }
        Map<java.util.UUID, String> tierById = tiers;
        Page<UserDTO> userDTOs = users.map(user -> {
            UserDTO dto = entityMapper.toUserDTO(user);
            dto.setTotalSpend(spend.getOrDefault(user.getId(), BigDecimal.ZERO));
            dto.setTier(tierById.getOrDefault(user.getId(), com.jewelry.backend.service.LoyaltyService.TIER_SILVER));
            return dto;
        });
        return ResponseEntity.ok(userDTOs);
    }

    @GetMapping("/analytics/kpis")
    @PreAuthorize("@access.has('dashboard.read')")
    @Operation(summary = "Get Dashboard KPIs")
    public ResponseEntity<Map<String, Object>> getKpis() {
        BigDecimal totalSales = orderRepository.sumTotalByStatusIn(List.of("COMPLETED", "DELIVERED"));

        long activeRfqs = rfqRepository.countByStatusIn(List.of("PENDING", "NEGOTIATING"));

        long newCustomers = userRepository.countByRole(com.jewelry.backend.security.StaffPermissions.ROLE_USER);

        return ResponseEntity.ok(Map.of(
                "totalSales", totalSales,
                "activeRfqs", activeRfqs,
                "newCustomers", newCustomers
        ));
    }


    @GetMapping("/settings")
    @PreAuthorize("@access.has('settings.read')")
    @Operation(summary = "Get Global Settings")
    public ResponseEntity<Map<String, String>> getSettings() {
        Map<String, String> settings = new java.util.HashMap<>();
        globalSettingRepository.findAll().forEach(s -> settings.put(s.getSettingKey(), s.getSettingValue()));
        return ResponseEntity.ok(settings);
    }

    @PutMapping("/settings")
    @PreAuthorize("@access.has('settings.write')")
    @org.springframework.transaction.annotation.Transactional
    @Operation(summary = "Update Global Settings")
    public ResponseEntity<Void> updateSettings(@RequestBody Map<String, String> newSettings) {
        if (newSettings == null || newSettings.isEmpty()) {
            return ResponseEntity.ok().build();
        }

        List<GlobalSetting> existingSettings = globalSettingRepository.findBySettingKeyIn(newSettings.keySet());
        Map<String, GlobalSetting> settingsMap = new java.util.HashMap<>();
        for (GlobalSetting setting : existingSettings) {
            settingsMap.put(setting.getSettingKey(), setting);
        }

        List<GlobalSetting> settingsToSave = new java.util.ArrayList<>();
        newSettings.forEach((key, value) -> {
            GlobalSetting setting = settingsMap.getOrDefault(key, new GlobalSetting());
            setting.setSettingKey(key);
            setting.setSettingValue(value);
            settingsToSave.add(setting);
        });

        globalSettingRepository.saveAll(settingsToSave);

        AuditLog log = new AuditLog();
        log.setEventType("SETTINGS_UPDATE");
        log.setDetails("Updated global settings.");
        log.setUserEmail(access.currentEmailOr("admin"));
        auditLogRepository.save(log);

        return ResponseEntity.ok().build();
    }

    @GetMapping("/logs")
    @PreAuthorize("@access.has('logs.read')")
    @Operation(summary = "Get Audit Logs")
    public ResponseEntity<Page<AuditLog>> getLogs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(auditLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(page, size)));
    }

    @GetMapping("/health")
    @PreAuthorize("@access.has('maintenance.write')")
    @Operation(summary = "Get System Health")
    public ResponseEntity<Map<String, Object>> getSystemHealth() {
        return ResponseEntity.ok(Map.of(
            "status", "UP",
            "cpuUsagePercent", cpuUsagePercent(),
            "memoryUsagePercent", memoryUsagePercent(),
            "uptimeHours", ManagementFactory.getRuntimeMXBean().getUptime() / (1000 * 60 * 60.0)
        ));
    }

    /**
     * Recent CPU use of the host or container, 0..100. The figures used to be
     * padded with Math.random() whenever the JVM reported nothing, so the
     * maintenance screen showed invented load; 0 now means "not reported".
     */
    static double cpuUsagePercent() {
        OperatingSystemMXBean os = ManagementFactory.getOperatingSystemMXBean();
        double load = -1;
        if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
            load = sun.getCpuLoad();
        }
        if (load < 0) {
            double average = os.getSystemLoadAverage();
            int cpus = Math.max(os.getAvailableProcessors(), 1);
            load = average < 0 ? 0 : average / cpus;
        }
        return Math.min(Math.max(load * 100, 0), 100);
    }

    /** Heap in use as a share of the maximum heap the JVM may grow to, 0..100. */
    static double memoryUsagePercent() {
        Runtime runtime = Runtime.getRuntime();
        long used = runtime.totalMemory() - runtime.freeMemory();
        long max = runtime.maxMemory() == Long.MAX_VALUE ? runtime.totalMemory() : runtime.maxMemory();
        return max > 0 ? Math.min(Math.max(100.0 * used / max, 0), 100) : 0;
    }

    @PostMapping("/backup")
    @PreAuthorize("@access.has('maintenance.write')")
    @Operation(summary = "Log a backup request (makes no backup; the server's nightly job does)")
    public ResponseEntity<Map<String, String>> triggerBackup() {
        AuditLog log = new AuditLog();
        log.setEventType("SYSTEM_BACKUP");
        log.setDetails("Manual database backup triggered.");
        log.setUserEmail(access.currentEmailOr("admin"));
        auditLogRepository.save(log);

        // The API does not dump the database (backups run on the server); say so
        // instead of reporting a finished backup with an invented file URL.
        return ResponseEntity.ok(Map.of(
            "status", "LOGGED",
            "message", "Backup request logged. Backups are taken every night by a job on the server; this request does not start one."
        ));
    }
}
