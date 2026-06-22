package com.barezen.saas.billing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.barezen.saas.billing.client.CatalogCheckoutDetail;
import com.barezen.saas.billing.client.CatalogClient;
import com.barezen.saas.billing.invoice.InvoiceEntity;
import com.barezen.saas.billing.invoice.InvoiceRepository;
import com.barezen.saas.billing.service.BillingService;
import com.barezen.saas.billing.service.SubscriptionInvoiceCommand;
import com.barezen.saas.billing.service.SubscriptionInvoiceService;
import com.barezen.saas.billing.web.AddInvoiceLineRequest;
import com.barezen.saas.billing.web.CreateInvoiceRequest;
import com.barezen.saas.billing.web.InvoiceView;
import com.barezen.saas.billing.web.MarkInvoicePaidRequest;
import com.barezen.saas.common.core.error.BareZenException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 订阅周期账单生成单元测试。
 */
class SubscriptionInvoiceServiceTest {

    private BillingService billingService;
    private InvoiceRepository invoiceRepository;
    private CatalogClient catalogClient;
    private SubscriptionInvoiceService service;

    @BeforeEach
    void setUp() {
        billingService = mock(BillingService.class);
        invoiceRepository = mock(InvoiceRepository.class);
        catalogClient = mock(CatalogClient.class);
        service = new SubscriptionInvoiceService(billingService, invoiceRepository, catalogClient);
    }

    @Test
    void createsAndFinalizesInvoiceFromCatalogPrice() {
        SubscriptionInvoiceCommand command = command();
        when(invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(any(), any()))
                .thenReturn(Optional.empty());
        when(catalogClient.findCheckoutDetail(command.planId(), command.priceId()))
                .thenReturn(Optional.of(detail(true)));
        InvoiceView draft = mock(InvoiceView.class);
        when(draft.id()).thenReturn(UUID.randomUUID());
        InvoiceView finalized = mock(InvoiceView.class);
        UUID finalizedId = UUID.randomUUID();
        when(finalized.id()).thenReturn(finalizedId);
        InvoiceView paid = mock(InvoiceView.class);
        when(billingService.createInvoice(any(CreateInvoiceRequest.class))).thenReturn(draft);
        when(billingService.finalizeInvoice(draft.id())).thenReturn(finalized);
        when(billingService.markPaid(any(), any(MarkInvoicePaidRequest.class)))
                .thenReturn(paid);

        Optional<InvoiceView> result = service.createForSubscription(command);

        assertTrue(result.isPresent());
        assertEquals(paid, result.get());
        verify(billingService).addLine(any(), any(AddInvoiceLineRequest.class));
        verify(billingService).finalizeInvoice(draft.id());
        verify(billingService).markPaid(any(), any(MarkInvoicePaidRequest.class));
    }

    @Test
    void returnsExistingInvoiceForSamePeriod() {
        SubscriptionInvoiceCommand command = command();
        InvoiceEntity existing = new InvoiceEntity();
        UUID invoiceId = UUID.randomUUID();
        existing.setId(invoiceId);
        InvoiceView view = mock(InvoiceView.class);
        when(invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(
                command.subscriptionId(), command.periodStart()))
                .thenReturn(Optional.of(existing));
        when(billingService.findInvoiceById(invoiceId)).thenReturn(view);

        Optional<InvoiceView> result = service.createForSubscription(command);

        assertTrue(result.isPresent());
        assertEquals(view, result.get());
        verifyNoInteractions(catalogClient);
        verify(billingService, never()).createInvoice(any());
    }

    @Test
    void skipsInactiveCatalogProduct() {
        SubscriptionInvoiceCommand command = command();
        when(invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(any(), any()))
                .thenReturn(Optional.empty());
        when(catalogClient.findCheckoutDetail(command.planId(), command.priceId()))
                .thenReturn(Optional.of(detail(false)));

        assertTrue(service.createForSubscription(command).isEmpty());
        verify(billingService, never()).createInvoice(any());
    }

    @Test
    void failsWhenCatalogUnavailable() {
        SubscriptionInvoiceCommand command = command();
        when(invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(any(), any()))
                .thenReturn(Optional.empty());
        when(catalogClient.findCheckoutDetail(command.planId(), command.priceId()))
                .thenReturn(Optional.empty());

        assertThrows(BareZenException.class, () -> service.createForSubscription(command));
        verify(billingService, never()).createInvoice(any());
    }

    @Test
    void skipsTrialSubscription() {
        SubscriptionInvoiceCommand command = new SubscriptionInvoiceCommand(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(),
                Instant.parse("2026-11-01T00:00:00Z"),
                Instant.parse("2026-12-01T00:00:00Z"), true, false);

        assertTrue(service.createForSubscription(command).isEmpty());
        verifyNoInteractions(catalogClient);
        verifyNoInteractions(billingService);
    }

    @Test
    void renewsWithArchivedPrice() {
        SubscriptionInvoiceCommand command = new SubscriptionInvoiceCommand(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(),
                Instant.parse("2026-11-01T00:00:00Z"),
                Instant.parse("2026-12-01T00:00:00Z"), false, true);
        when(invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(any(), any()))
                .thenReturn(Optional.empty());
        when(catalogClient.findCheckoutDetail(command.planId(), command.priceId()))
                .thenReturn(Optional.of(detail(false)));
        InvoiceView draft = mock(InvoiceView.class);
        when(draft.id()).thenReturn(UUID.randomUUID());
        InvoiceView finalized = mock(InvoiceView.class);
        when(finalized.id()).thenReturn(UUID.randomUUID());
        InvoiceView paid = mock(InvoiceView.class);
        when(billingService.createInvoice(any(CreateInvoiceRequest.class))).thenReturn(draft);
        when(billingService.finalizeInvoice(draft.id())).thenReturn(finalized);
        when(billingService.markPaid(any(), any(MarkInvoicePaidRequest.class)))
                .thenReturn(paid);

        Optional<InvoiceView> result = service.createForSubscription(command);

        assertTrue(result.isPresent());
        verify(billingService).addLine(any(), any(AddInvoiceLineRequest.class));
    }

    @Test
    void skipsArchivedPriceWhenNotAllowed() {
        SubscriptionInvoiceCommand command = command();
        when(invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(any(), any()))
                .thenReturn(Optional.empty());
        when(catalogClient.findCheckoutDetail(command.planId(), command.priceId()))
                .thenReturn(Optional.of(detail(false)));

        assertTrue(service.createForSubscription(command).isEmpty());
        verify(billingService, never()).createInvoice(any());
    }

    @Test
    void detectsExistingInvoiceForSubscriptionPeriod() {
        UUID subscriptionId = UUID.randomUUID();
        Instant periodStart = Instant.parse("2026-11-01T00:00:00Z");
        when(invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(subscriptionId, periodStart))
                .thenReturn(Optional.of(new InvoiceEntity()));

        assertTrue(service.existsForSubscription(subscriptionId, periodStart));
    }

    @Test
    void reportsNoInvoiceForSubscriptionPeriod() {
        UUID subscriptionId = UUID.randomUUID();
        Instant periodStart = Instant.parse("2026-11-01T00:00:00Z");
        when(invoiceRepository.findFirstBySubscriptionIdAndPeriodStart(subscriptionId, periodStart))
                .thenReturn(Optional.empty());

        assertFalse(service.existsForSubscription(subscriptionId, periodStart));
    }

    @Test
    void doesNotQueryForMissingBusinessKey() {
        assertFalse(service.existsForSubscription(null, Instant.now()));
        assertFalse(service.existsForSubscription(UUID.randomUUID(), null));

        verifyNoInteractions(invoiceRepository);
    }

    private static SubscriptionInvoiceCommand command() {
        return new SubscriptionInvoiceCommand(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2026-12-01T00:00:00Z"),
                false, false);
    }

    private static CatalogCheckoutDetail detail(boolean active) {
        return new CatalogCheckoutDetail(UUID.randomUUID(), "产品", UUID.randomUUID(), "套餐",
                "MONTH", 1, UUID.randomUUID(), 9900, "CNY", active);
    }
}