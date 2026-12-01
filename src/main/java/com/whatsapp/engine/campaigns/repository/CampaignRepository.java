package com.whatsapp.engine.campaigns.repository;

import com.whatsapp.engine.campaigns.Campaign;
import com.whatsapp.engine.campaigns.CampaignStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignRepository extends JpaRepository<Campaign, UUID> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select c from Campaign c where c.id = :id and c.organization.id = :organizationId")
    Optional<Campaign> findForUpdate(@org.springframework.data.repository.query.Param("id") UUID id,
            @org.springframework.data.repository.query.Param("organizationId") UUID organizationId);

    Page<Campaign> findByOrganizationId(UUID organizationId, Pageable pageable);

    @EntityGraph(attributePaths = "organization")
    Optional<Campaign> findByIdAndOrganizationId(UUID id, UUID organizationId);

    @EntityGraph(attributePaths = "organization")
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<Campaign> findTop25ByStatusInAndScheduledAtLessThanEqualOrderByScheduledAtAsc(
            Collection<CampaignStatus> statuses,
            Instant scheduledAt
    );
}
