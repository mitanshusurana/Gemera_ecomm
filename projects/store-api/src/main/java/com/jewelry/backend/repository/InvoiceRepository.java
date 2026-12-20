package com.jewelry.backend.repository;

import com.jewelry.backend.entity.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID> {
    Optional<Invoice> findByOrderId(UUID orderId);

    java.util.List<Invoice> findByOrderIdIn(java.util.Collection<UUID> orderIds);
    Optional<Invoice> findByRepairJobId(UUID repairJobId);
}
