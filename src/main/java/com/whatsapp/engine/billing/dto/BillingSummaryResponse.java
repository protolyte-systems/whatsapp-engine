package com.whatsapp.engine.billing.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record BillingSummaryResponse(
        // All-time invoice totals
        BigDecimal totalAmount,
        BigDecimal paidAmount,
        BigDecimal pendingAmount,

        // Current billing-cycle invoice totals
        BigDecimal currentCycleTotalAmount,
        BigDecimal currentCyclePaidAmount,
        BigDecimal currentCyclePendingAmount,

        // Subscription details
        Instant nextBillingDate,
        String currentBillingCycle
) {
}