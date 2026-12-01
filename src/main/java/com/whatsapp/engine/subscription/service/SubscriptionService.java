
package com.whatsapp.engine.subscription.service;

import com.whatsapp.engine.common.exception.ApplicationException;
import com.whatsapp.engine.organization.Organization;
import com.whatsapp.engine.organization.repository.OrganizationRepository;
import com.whatsapp.engine.plans.Plan;
import com.whatsapp.engine.plans.repository.PlanRepository;
import com.whatsapp.engine.subscription.BillingCycle;
import com.whatsapp.engine.subscription.Subscription;
import com.whatsapp.engine.subscription.SubscriptionStatus;
import com.whatsapp.engine.subscription.dto.SubscriptionRequest;
import com.whatsapp.engine.subscription.dto.SubscriptionResponse;
import com.whatsapp.engine.subscription.repository.SubscriptionRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubscriptionService {

    private final SubscriptionRepository subscriptionRepository;
    private final PlanRepository planRepository;
    private final OrganizationRepository organizationRepository;

    public SubscriptionService(
            SubscriptionRepository subscriptionRepository,
            PlanRepository planRepository,
            OrganizationRepository organizationRepository
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.planRepository = planRepository;
        this.organizationRepository = organizationRepository;
    }

    @Transactional(readOnly = true)
    public SubscriptionResponse getCurrentSubscription(UUID organizationId) {
        return subscriptionRepository
                .findFirstByOrganizationIdAndStatusOrderByCreatedAtDesc(
                        organizationId,
                        SubscriptionStatus.ACTIVE
                )
                .map(this::toResponse)
                .orElse(null);
    }

    @Transactional
    public SubscriptionResponse requestPlanChange(
            UUID organizationId,
            SubscriptionRequest request
    ) {
        Organization organization = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApplicationException(
                        HttpStatus.NOT_FOUND,
                        "ORGANIZATION_NOT_FOUND",
                        "Organization not found"
                ));

        Plan plan = planRepository.findById(request.planId())
                .filter(Plan::isActive)
                .orElseThrow(() -> new ApplicationException(
                        HttpStatus.NOT_FOUND,
                        "PLAN_NOT_FOUND",
                        "Active plan not found"
                ));

        Instant now = Instant.now();

        Subscription subscription = subscriptionRepository
                .findFirstByOrganizationIdAndStatusOrderByCreatedAtDesc(
                        organizationId,
                        SubscriptionStatus.ACTIVE
                )
                .orElse(null);

        if (subscription == null) {
            subscription = new Subscription();
            subscription.setOrganization(organization);
            subscription.setStartedAt(now);
        }

        subscription.setPlan(plan);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(request.billingCycle());
        subscription.setCurrentPeriodStart(now);

        LocalDate today = now.atZone(ZoneOffset.UTC).toLocalDate();

        LocalDate periodEnd = request.billingCycle() == BillingCycle.MONTHLY
                ? today.plusMonths(1)
                : today.plusYears(1);

        subscription.setCurrentPeriodEnd(
                periodEnd.atStartOfDay(ZoneOffset.UTC).toInstant()
        );

        subscription.setCancelledAt(null);

        Subscription saved = subscriptionRepository.save(subscription);

        return toResponse(saved);
    }

    private SubscriptionResponse toResponse(Subscription subscription) {
        return new SubscriptionResponse(
                subscription.getId(),
                subscription.getPlan().getId(),
                subscription.getPlan().getName(),
                subscription.getStatus(),
                subscription.getBillingCycle(),
                subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(),
                subscription.getStartedAt(),
                subscription.getCancelledAt()
                
        );
    }
}
