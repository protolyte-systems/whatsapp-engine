package com.whatsapp.engine.campaigns.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.whatsapp.engine.auth.User;
import com.whatsapp.engine.campaigns.*;
import com.whatsapp.engine.campaigns.dto.*;
import com.whatsapp.engine.campaigns.repository.*;
import com.whatsapp.engine.common.exception.ApplicationException;
import com.whatsapp.engine.contacts.Contact;
import com.whatsapp.engine.contacts.repository.ContactRepository;
import com.whatsapp.engine.messaging.MessageType;
import com.whatsapp.engine.messaging.dto.*;
import com.whatsapp.engine.messaging.service.MessagingService;
import com.whatsapp.engine.templates.service.TemplateService;
import java.time.Instant;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.StringUtils;

@Service
public class CampaignService {
    private final CampaignMessageRepository targets;
    private final CampaignProcessor processor;
    private final CampaignRepository campaigns;
    private final ContactRepository contacts;
    private final ObjectMapper mapper;
    private final TemplateService templates;
    private final MessagingService messaging;
    private final CampaignPersonalization personalization;

    public CampaignService(CampaignMessageRepository targets, CampaignProcessor processor,
            CampaignRepository campaigns, ContactRepository contacts, ObjectMapper mapper,
            TemplateService templates, MessagingService messaging, CampaignPersonalization personalization) {
        this.targets = targets; this.processor = processor; this.campaigns = campaigns;
        this.contacts = contacts; this.mapper = mapper; this.templates = templates;
        this.messaging = messaging; this.personalization = personalization;
    }

    @Transactional
    public CampaignResponse createCampaign(CreateCampaignRequest request, User user) {
        if (request.scheduledAt() != null && !request.scheduledAt().isAfter(Instant.now()))
            throw bad("SCHEDULE_INVALID", "Choose a schedule in the future");
        if (request.messageType() == MessageType.TEXT && !StringUtils.hasText(request.textBody()))
            throw bad("TEXT_BODY_REQUIRED", "Text body is required");
        List<String> parameters = request.templateParameters() == null ? List.of() : request.templateParameters();
        if (request.messageType() == MessageType.TEMPLATE)
            templates.validate(user.getOrganization(), request.templateName(), request.templateLanguage(), parameters);

        List<UUID> ids = new ArrayList<>(new LinkedHashSet<>(request.contactIds()));
        List<Contact> selected = contacts.findByOrganizationIdAndIdIn(user.getOrganization().getId(), ids);
        if (selected.size() != ids.size()) throw bad("CONTACTS_INVALID", "One or more contacts do not belong to this organization");
        List<Contact> eligible = selected.stream().filter(contact -> contact.isActive() && !contact.isOptedOut()).toList();
        if (eligible.isEmpty()) throw bad("AUDIENCE_EMPTY", "No active, subscribed contacts remain in the audience");

        Campaign campaign = new Campaign();
        campaign.setOrganization(user.getOrganization());
        campaign.setName(request.name().trim());
        campaign.setMessageType(request.messageType());
        campaign.setTextBody(request.textBody());
        campaign.setTemplateName(request.templateName());
        campaign.setTemplateLanguage(request.templateLanguage());
        try { campaign.setTemplateParameters(mapper.writeValueAsString(parameters)); }
        catch (Exception exception) { throw bad("PARAMETERS_INVALID", "Invalid template parameters"); }
        campaign.setScheduledAt(request.scheduledAt());
        campaign.setStatus(request.scheduledAt() == null ? CampaignStatus.DRAFT : CampaignStatus.SCHEDULED);
        campaign.setTotalRecipients(selected.size());
        campaign.setSkippedCount(selected.size() - eligible.size());
        campaigns.save(campaign);
        targets.saveAll(selected.stream().map(contact -> {
            CampaignMessage target = new CampaignMessage();
            target.setCampaign(campaign);
            target.setContact(contact);
            if (!contact.isActive() || contact.isOptedOut()) {
                target.setStatus(CampaignMessageStatus.SKIPPED);
                target.setFailureReason("Contact inactive or opted out");
            }
            return target;
        }).toList());
        return toResponse(campaign);
    }

    @Transactional(readOnly = true)
    public Page<CampaignResponse> getCampaigns(Pageable pageable, User user) {
        return campaigns.findByOrganizationId(user.getOrganization().getId(), pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public CampaignResponse getCampaign(UUID id, User user) { return toResponse(find(id, user)); }

    @Transactional(readOnly = true)
    public Page<CampaignRecipientResponse> getRecipients(UUID id, Pageable pageable, User user) {
        find(id, user);
        return targets.findByCampaignId(id, pageable).map(target -> {
            var message = target.getMessage();
            return new CampaignRecipientResponse(target.getId(), target.getContact().getId(), target.getContact().getName(),
                    target.getContact().getPhoneNumber(), target.getStatus(), message == null ? null : message.getStatus(),
                    target.getRetryCount(), message != null && message.getFailureReason() != null ? message.getFailureReason() : target.getFailureReason(),
                    target.getSentAt(), message == null ? null : message.getDeliveredAt(), message == null ? null : message.getReadAt());
        });
    }

    @Transactional
    public CampaignResponse launchCampaign(UUID id, User user) {
        Campaign campaign = campaigns.findForUpdate(id, user.getOrganization().getId()).orElseThrow(this::notFound);
        if (!List.of(CampaignStatus.DRAFT, CampaignStatus.SCHEDULED, CampaignStatus.PARTIALLY_FAILED, CampaignStatus.FAILED).contains(campaign.getStatus()))
            throw new ApplicationException(HttpStatus.CONFLICT, "CAMPAIGN_NOT_LAUNCHABLE", "This campaign cannot be launched");
        if (targets.findTargetIds(id, List.of(CampaignMessageStatus.PENDING, CampaignMessageStatus.FAILED)).isEmpty())
            throw bad("NO_RETRY_TARGETS", "No pending recipients or failures below the three-attempt limit remain");
        start(campaign);
        return toResponse(campaign);
    }

    @Transactional
    public CampaignResponse cancelCampaign(UUID id, User user) {
        Campaign campaign = campaigns.findForUpdate(id, user.getOrganization().getId()).orElseThrow(this::notFound);
        if (!List.of(CampaignStatus.DRAFT, CampaignStatus.SCHEDULED).contains(campaign.getStatus()))
            throw bad("CANCEL_INVALID", "Only draft or scheduled campaigns can be cancelled");
        campaign.setStatus(CampaignStatus.CANCELLED);
        campaign.setCompletedAt(Instant.now());
        return toResponse(campaign);
    }

    @Transactional
    public void launchDueCampaigns() {
        campaigns.findTop25ByStatusInAndScheduledAtLessThanEqualOrderByScheduledAtAsc(List.of(CampaignStatus.SCHEDULED), Instant.now())
                .forEach(this::start);
    }

    private void start(Campaign campaign) {
        campaign.setStatus(CampaignStatus.RUNNING);
        campaign.setLaunchedAt(Instant.now());
        campaign.setCompletedAt(null);
        campaigns.save(campaign);
        UUID id = campaign.getId();
        // The asynchronous worker must see the committed RUNNING state.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { processor.processCampaignAsync(id); }
        });
    }

    @Transactional
    public MessageResponse testCampaign(CampaignTestRequest request, User user) {
        Contact contact = contacts.findByIdAndOrganizationId(request.contactId(), user.getOrganization().getId())
                .orElseThrow(() -> bad("CONTACT_INVALID", "Select a contact from this organization"));
        if (!contact.isActive() || contact.isOptedOut()) throw bad("CONTACT_OPTED_OUT", "Cannot send to an inactive or opted-out contact");
        templates.validate(user.getOrganization(), request.templateName(), request.templateLanguage(), request.templateParameters());
        return messaging.sendTemplateMessage(new SendTemplateMessageRequest(contact.getPhoneNumber(), request.templateName(),
                request.templateLanguage(), personalization.render(request.templateParameters(), contact)), user);
    }

    private Campaign find(UUID id, User user) {
        return campaigns.findByIdAndOrganizationId(id, user.getOrganization().getId()).orElseThrow(this::notFound);
    }
    private ApplicationException notFound() { return new ApplicationException(HttpStatus.NOT_FOUND, "CAMPAIGN_NOT_FOUND", "Campaign not found"); }
    private ApplicationException bad(String code, String message) { return new ApplicationException(HttpStatus.BAD_REQUEST, code, message); }

    CampaignResponse toResponse(Campaign campaign) {
        List<String> parameters;
        try { parameters = mapper.readValue(campaign.getTemplateParameters(), new TypeReference<List<String>>() {}); }
        catch (Exception exception) { parameters = List.of(); }
        int pending = Math.max(0, campaign.getTotalRecipients() - campaign.getSentCount() - campaign.getFailedCount() - campaign.getSkippedCount());
        return new CampaignResponse(campaign.getId(), campaign.getOrganization().getId(), campaign.getName(), campaign.getMessageType(),
                campaign.getStatus(), campaign.getScheduledAt(), campaign.getLaunchedAt(), campaign.getCompletedAt(),
                new CampaignResponse.CampaignAnalytics(campaign.getTotalRecipients(), campaign.getSentCount(), campaign.getFailedCount(), pending, campaign.getSkippedCount()),
                campaign.getTemplateName(), campaign.getTemplateLanguage(), campaign.getTextBody(), parameters);
    }
}
