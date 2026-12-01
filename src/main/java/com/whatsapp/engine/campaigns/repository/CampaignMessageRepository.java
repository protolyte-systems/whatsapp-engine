package com.whatsapp.engine.campaigns.repository;

import com.whatsapp.engine.campaigns.CampaignMessage;
import com.whatsapp.engine.campaigns.CampaignMessageStatus;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CampaignMessageRepository extends JpaRepository<CampaignMessage, UUID> {

    long countByCampaignIdAndStatus(UUID campaignId, CampaignMessageStatus status);

    @EntityGraph(attributePaths = {"campaign", "campaign.organization", "contact"})
    List<CampaignMessage> findByCampaignIdAndStatusIn(UUID campaignId, Collection<CampaignMessageStatus> statuses);

    List<CampaignMessage> findByCampaignId(UUID campaignId);

    @EntityGraph(attributePaths = {"contact", "message"})
    org.springframework.data.domain.Page<CampaignMessage> findByCampaignId(UUID campaignId, org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Query("select m.id from CampaignMessage m where m.campaign.id = :campaignId and m.status in :statuses and m.retryCount < 3")
    List<UUID> findTargetIds(@org.springframework.data.repository.query.Param("campaignId") UUID campaignId,
            @org.springframework.data.repository.query.Param("statuses") Collection<CampaignMessageStatus> statuses);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select m from CampaignMessage m where m.id = :id")
    java.util.Optional<CampaignMessage> findForUpdate(@org.springframework.data.repository.query.Param("id") UUID id);
}
