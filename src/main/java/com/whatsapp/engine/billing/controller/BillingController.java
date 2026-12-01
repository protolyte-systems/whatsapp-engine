
package com.whatsapp.engine.billing.controller;

import com.whatsapp.engine.auth.User;
import com.whatsapp.engine.billing.InvoiceStatus;
import com.whatsapp.engine.billing.dto.BillingSummaryResponse;
import com.whatsapp.engine.billing.dto.InvoiceResponse;
import com.whatsapp.engine.billing.dto.UsageSnapshotResponse;
import com.whatsapp.engine.billing.service.BillingService;
import com.whatsapp.engine.common.api.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

import org.springframework.validation.annotation.Validated;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/billing")
@PreAuthorize("hasRole('ORG_ADMIN')")
@Validated
@Tag(
        name = "Billing",
        description = "Organization billing, invoices and usage APIs"
)
public class BillingController {

    private final BillingService billingService;

    public BillingController(BillingService billingService) {
        this.billingService = billingService;
    }

    // ==========================================
    // BILLING SUMMARY
    // ==========================================

    @GetMapping("/summary")
    @Operation(summary = "Get billing summary with all-time and current-cycle totals")
    public ResponseEntity<ApiResponse<BillingSummaryResponse>> getBillingSummary(
            @AuthenticationPrincipal User user
    ) {
        BillingSummaryResponse response =
                billingService.getBillingSummary(
                        user.getOrganization().getId()
                );

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Billing summary retrieved successfully",
                        response
                )
        );
    }

    // ==========================================
    // INVOICE LIST
    // ==========================================

    @GetMapping("/invoices")
    @Operation(summary = "Get paginated invoice history with optional filters")
    public ResponseEntity<ApiResponse<Page<InvoiceResponse>>> getInvoices(
            @AuthenticationPrincipal User user,

            @Parameter(description = "Filter invoices by status")
            @RequestParam(required = false) InvoiceStatus status,

            @Parameter(description = "Filter invoices from this date and time (ISO-8601)")
            @RequestParam(required = false) Instant startDate,

            @Parameter(description = "Filter invoices up to this date and time (ISO-8601)")
            @RequestParam(required = false) Instant endDate,

            @Parameter(description = "Page number, starting from 0")
            @RequestParam(defaultValue = "0")
            @Min(0) int page,

            @Parameter(description = "Number of records per page (1-100)")
            @RequestParam(defaultValue = "10")
            @Min(1)
            @Max(100) int size
    ) {

        PageRequest pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Direction.DESC,
                        "invoiceDate"
                )
        );

        Page<InvoiceResponse> response =
                billingService.getInvoices(
                        user.getOrganization().getId(),
                        status,
                        startDate,
                        endDate,
                        pageable
                );

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Invoices retrieved successfully",
                        response
                )
        );
    }

    // ==========================================
    // SINGLE INVOICE DETAILS
    // ==========================================

    @GetMapping("/invoices/{invoiceId}")
    @Operation(summary = "Get invoice details by ID")
    public ResponseEntity<ApiResponse<InvoiceResponse>> getInvoice(
            @AuthenticationPrincipal User user,

            @Parameter(description = "Invoice UUID")
            @PathVariable UUID invoiceId
    ) {

        InvoiceResponse response =
                billingService.getInvoice(
                        user.getOrganization().getId(),
                        invoiceId
                );

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Invoice retrieved successfully",
                        response
                )
        );
    }

    // ==========================================
    // DOWNLOAD SINGLE INVOICE PDF
    // ==========================================

    @GetMapping("/invoices/{invoiceId}/pdf")
    @Operation(summary = "Download an invoice as a PDF")
    public ResponseEntity<byte[]> downloadInvoicePdf(
            @AuthenticationPrincipal User user,

            @Parameter(description = "Invoice UUID")
            @PathVariable UUID invoiceId
    ) {

        byte[] pdf = billingService.getInvoicePdf(
                user.getOrganization().getId(),
                invoiceId
        );

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(
                                        "invoice-" + invoiceId + ".pdf"
                                )
                                .build()
                                .toString()
                )
                .body(pdf);
    }

    // ==========================================
    // DOWNLOAD INVOICES ZIP
    // ==========================================

    @GetMapping(
            value = "/invoices/download",
            produces = "application/zip"
    )
    @Operation(summary = "Download all invoice PDFs as a ZIP for a date range")
    public ResponseEntity<byte[]> downloadInvoicesZip(
            @AuthenticationPrincipal User user,

            @Parameter(
                    description = "Start date and time (ISO-8601)",
                    required = true
            )
            @RequestParam Instant startDate,

            @Parameter(
                    description = "End date and time (ISO-8601)",
                    required = true
            )
            @RequestParam Instant endDate
    ) {

        byte[] zip = billingService.downloadInvoicesZip(
                user.getOrganization().getId(),
                startDate,
                endDate
        );

        return ResponseEntity.ok()
                .contentType(
                        MediaType.parseMediaType("application/zip")
                )
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename("invoices.zip")
                                .build()
                                .toString()
                )
                .body(zip);
    }

    // ==========================================
    // USAGE HISTORY
    // ==========================================

    @GetMapping("/usage")
    @Operation(summary = "Get organization billing usage history")
    public ResponseEntity<ApiResponse<List<UsageSnapshotResponse>>> getUsageHistory(
            @AuthenticationPrincipal User user
    ) {

        List<UsageSnapshotResponse> response =
                billingService.getUsageHistory(
                        user.getOrganization().getId()
                );

        return ResponseEntity.ok(
                ApiResponse.success(
                        "Usage history retrieved successfully",
                        response
                )
        );
    }

    // ==========================================
    // CURRENT BILLING CYCLE USAGE
    // ==========================================

    @GetMapping("/usage/current")
    @Operation(summary = "Get usage for the current billing cycle")
    public ResponseEntity<ApiResponse<UsageSnapshotResponse>> getCurrentUsage(
            @AuthenticationPrincipal User user
    ) {

        UsageSnapshotResponse response =
                billingService.getCurrentUsage(
                        user.getOrganization().getId()
                );

        return ResponseEntity.ok(
                ApiResponse.success(
                        response == null
                                ? "No usage data available for the current billing cycle"
                                : "Current billing cycle usage retrieved successfully",
                        response
                )
        );
    }
}
