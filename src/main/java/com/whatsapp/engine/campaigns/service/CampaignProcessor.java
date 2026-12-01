package com.whatsapp.engine.campaigns.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.whatsapp.engine.campaigns.*;
import com.whatsapp.engine.campaigns.repository.*;
import com.whatsapp.engine.messaging.*;
import com.whatsapp.engine.messaging.client.*;
import com.whatsapp.engine.messaging.repository.MessageRepository;
import java.time.Instant;
import java.util.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class CampaignProcessor {
    private final CampaignMessageRepository targets;
    private final CampaignRepository campaigns;
    private final MessageRepository messages;
    private final MetaWhatsAppClient meta;
    private final ObjectMapper mapper;
    private final CampaignPersonalization personalization;
    private final TransactionTemplate transaction;

    public CampaignProcessor(CampaignMessageRepository targets, CampaignRepository campaigns, MessageRepository messages,
            MetaWhatsAppClient meta, ObjectMapper mapper, CampaignPersonalization personalization, PlatformTransactionManager manager) {
        this.targets = targets; this.campaigns = campaigns; this.messages = messages;
        this.meta = meta; this.mapper = mapper; this.personalization = personalization;
        this.transaction = new TransactionTemplate(manager);
    }

    @Async
    public void processCampaignAsync(UUID campaignId) {
        try {
            List<UUID> ids = transaction.execute(status -> targets.findTargetIds(campaignId,
                    List.of(CampaignMessageStatus.PENDING, CampaignMessageStatus.FAILED)));
            if (ids != null) for (UUID id : ids) {
                // Commit each recipient independently; no transaction spans the whole campaign.
                transaction.executeWithoutResult(status -> send(id));
                transaction.executeWithoutResult(status -> refresh(campaignId, false));
            }
            transaction.executeWithoutResult(status -> refresh(campaignId, true));
        } catch (RuntimeException exception) {
            log.error("Campaign worker failed. campaignId={}", campaignId, exception);
            transaction.executeWithoutResult(status -> campaigns.findById(campaignId).ifPresent(campaign -> {
                campaign.setStatus(CampaignStatus.FAILED);
                campaign.setCompletedAt(Instant.now());
            }));
        }
    }

    private void send(UUID id) {
        CampaignMessage target = targets.findForUpdate(id).orElseThrow();
        if (target.getStatus() == CampaignMessageStatus.SENT || target.getStatus() == CampaignMessageStatus.SKIPPED || target.getRetryCount() >= 3) return;
        Campaign campaign = target.getCampaign();
        if (campaign.getStatus() != CampaignStatus.RUNNING) return;
        var contact = target.getContact();
        // Recheck consent when dispatching a scheduled campaign, not only when it is created.
        if (!contact.isActive() || contact.isOptedOut()) {
            target.setStatus(CampaignMessageStatus.SKIPPED);
            target.setFailureReason("Contact inactive or opted out");
            return;
        }
        target.setRetryCount(target.getRetryCount() + 1);
        target.setLastAttemptAt(Instant.now());
        Message message = new Message();
        message.setOrganization(campaign.getOrganization());
        message.setContact(contact);
        message.setCampaign(campaign);
        message.setRecipientPhoneNumber(contact.getPhoneNumber());
        message.setDirection(MessageDirection.OUTBOUND);
        message.setMessageType(campaign.getMessageType());
        message.setStatus(MessageStatus.ACCEPTED);
        message.setTextBody(campaign.getTextBody());
        message.setTemplateName(campaign.getTemplateName());
        message.setTemplateLanguage(campaign.getTemplateLanguage());
        messages.save(message);
        target.setMessage(message);
        try {
            var organization = campaign.getOrganization();
            if (organization.getWhatsappPhoneNumberId() == null || organization.getWhatsappAccessToken() == null)
                throw new IllegalStateException("WhatsApp credentials are not configured");
            MetaWhatsAppSendResponse response;
            if (campaign.getMessageType() == MessageType.TEXT) {
                response = meta.sendTextMessage(organization.getWhatsappPhoneNumberId(), organization.getWhatsappAccessToken(), contact.getPhoneNumber(), campaign.getTextBody());
            } else {
                List<String> parameters = personalization.render(mapper.readValue(campaign.getTemplateParameters(), new TypeReference<List<String>>() {}), contact);
                message.setTemplateParameters(mapper.writeValueAsString(parameters));
                response = meta.sendTemplateMessage(organization.getWhatsappPhoneNumberId(), organization.getWhatsappAccessToken(), contact.getPhoneNumber(),
                        campaign.getTemplateName(), campaign.getTemplateLanguage(), parameters);
            }
            message.setMetaMessageId(response.messageId());
            message.setMetaResponse(response.rawResponse());
            message.setSentAt(Instant.now());
            target.setStatus(CampaignMessageStatus.SENT);
            target.setFailureReason(null);
            target.setSentAt(message.getSentAt());
        } catch (Exception exception) {
            message.setStatus(MessageStatus.FAILED);
            message.setFailedAt(Instant.now());
            message.setFailureReason(exception.getMessage());
            target.setStatus(CampaignMessageStatus.FAILED);
            target.setFailureReason(exception.getMessage());
        }
    }

    private void refresh(UUID id, boolean finished) {
        Campaign campaign = campaigns.findById(id).orElseThrow();
        int sent = (int) targets.countByCampaignIdAndStatus(id, CampaignMessageStatus.SENT);
        int failed = (int) targets.countByCampaignIdAndStatus(id, CampaignMessageStatus.FAILED);
        int skipped = (int) targets.countByCampaignIdAndStatus(id, CampaignMessageStatus.SKIPPED);
        campaign.setSentCount(sent); campaign.setFailedCount(failed); campaign.setSkippedCount(skipped);
        if (finished) {
            campaign.setStatus(failed > 0 ? CampaignStatus.PARTIALLY_FAILED : CampaignStatus.COMPLETED);
            campaign.setCompletedAt(Instant.now());
        }
    }
}
