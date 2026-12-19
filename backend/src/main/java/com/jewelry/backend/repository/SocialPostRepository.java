package com.jewelry.backend.repository;

import com.jewelry.backend.entity.SocialPost;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public interface SocialPostRepository extends JpaRepository<SocialPost, UUID> {

    @Query("""
            select p from SocialPost p
            where p.status = :approved
              and p.channel in :channels
              and (p.scheduledAt is null or p.scheduledAt <= :now)
            order by p.scheduledAt asc nulls first
            """)
    List<SocialPost> findDue(@Param("approved") SocialPost.Status approved,
                             @Param("channels") List<SocialPost.Channel> channels, @Param("now") LocalDateTime now);

    default List<SocialPost> findDue(List<SocialPost.Channel> channels, LocalDateTime now) {
        return findDue(SocialPost.Status.APPROVED, channels, now);
    }

    /** Atomically moves APPROVED to PUBLISHING; 1 when this caller won the claim. */
    @Modifying
    @Query("""
            update SocialPost p set p.status = :publishing, p.attempts = p.attempts + 1
            where p.id = :id and p.status = :approved
            """)
    int claim(@Param("id") UUID id, @Param("approved") SocialPost.Status approved,
              @Param("publishing") SocialPost.Status publishing);

    default int claim(UUID id) {
        return claim(id, SocialPost.Status.APPROVED, SocialPost.Status.PUBLISHING);
    }

    @Query("""
            select p from SocialPost p
            where (:anyStatus = true or p.status = :status)
              and (:anyChannel = true or p.channel = :channel)
            """)
    Page<SocialPost> search(@Param("anyStatus") boolean anyStatus, @Param("status") SocialPost.Status status,
                            @Param("anyChannel") boolean anyChannel, @Param("channel") SocialPost.Channel channel,
                            Pageable pageable);

    boolean existsByProductIdAndChannelAndCreatedAtAfter(UUID productId, SocialPost.Channel channel, LocalDateTime after);
}
