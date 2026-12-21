package com.jewelry.backend.repository;

import com.jewelry.backend.entity.CustomInquiry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

// The id is the UUID every entity inherits from BaseEntity. It was declared
// as Long here, so a status change could never find its row.
@Repository
public interface CustomInquiryRepository extends JpaRepository<CustomInquiry, UUID> {
}
