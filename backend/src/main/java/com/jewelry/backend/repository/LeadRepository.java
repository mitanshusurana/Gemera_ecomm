package com.jewelry.backend.repository;

import com.jewelry.backend.entity.Lead;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface LeadRepository extends JpaRepository<Lead, UUID> {

    List<Lead> findByPhone(String phone);

    List<Lead> findByEmailIgnoreCase(String email);

    List<Lead> findByInstagramIgnoreCase(String instagram);

    List<Lead> findByWebsiteIgnoreCase(String website);

    @Query("""
            select l from Lead l
            where (:anyStage = true or l.stage = :stage)
              and (:q = ''
                   or lower(l.name) like :q or lower(coalesce(l.businessName, '')) like :q
                   or lower(coalesce(l.city, '')) like :q or lower(coalesce(l.interest, '')) like :q
                   or coalesce(l.phone, '') like :q or lower(coalesce(l.email, '')) like :q)
            """)
    Page<Lead> search(@Param("anyStage") boolean anyStage, @Param("stage") Lead.Stage stage, @Param("q") String q, Pageable pageable);

    long countByStage(Lead.Stage stage);

    long countByCreatedAtAfter(LocalDateTime since);

    List<Lead> findByNextFollowUpAtBeforeAndStageIn(LocalDateTime before, List<Lead.Stage> stages);
}
