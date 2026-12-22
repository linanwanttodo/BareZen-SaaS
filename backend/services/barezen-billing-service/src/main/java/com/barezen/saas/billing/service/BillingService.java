package com.barezen.saas.billing.service;

import com.barezen.saas.billing.counter.InvoiceCounterEntity;
import com.barezen.saas.billing.counter.InvoiceCounterInitializer;
import com.barezen.saas.billing.counter.InvoiceCounterRepository;
import com.barezen.saas.billing.invoice.InvoiceEntity;
import com.barezen.saas.billing.invoice.InvoiceLineEntity;
import com.barezen.saas.billing.invoice.InvoiceLineRepository;
import com.barezen.saas.billing.invoice.InvoiceRepository;
import com.barezen.saas.billing.invoice.InvoiceStatus;
import com.barezen.saas.billing.web.AddInvoiceLineRequest;
import com.barezen.saas.billing.web.CreateInvoiceRequest;
import com.barezen.saas.billing.web.InvoiceLineView;
import com.barezen.saas.billing.web.InvoiceView;
import com.barezen.saas.billing.web.MarkInvoicePaidRequest;
import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账单业务：创建、明细维护、定稿、付款与作废。
 */
@Service
public class BillingService {

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String STATUS_CONFLICT_MESSAGE = "账单状态不允许该操作";

    private final InvoiceRepository invoiceRepository;
    private final InvoiceLineRepository invoiceLineRepository;
    private final InvoiceCounterRepository invoiceCounterRepository;
    private final InvoiceCounterInitializer invoiceCounterInitializer;

    public BillingService(InvoiceRepository invoiceRepository,
                          InvoiceLineRepository invoiceLineRepository,
                          InvoiceCounterRepository invoiceCounterRepository,
                          InvoiceCounterInitializer invoiceCounterInitializer) {
        this.invoiceRepository = invoiceRepository;
        this.invoiceLineRepository = invoiceLineRepository;
        this.invoiceCounterRepository = invoiceCounterRepository;
        this.invoiceCounterInitializer = invoiceCounterInitializer;
    }

    /**
     * 创建草稿账单，金额为 0，编号先使用临时值。
     */
    @Transactional
    public InvoiceView createInvoice(CreateInvoiceRequest request) {
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        UUID tenantId = requireId(request.tenantId(), "tenantId", "租户 ID");
        UUID customerId = requireId(request.customerId(), "customerId", "客户 ID");
        String currency = BillingRules.requireCurrency(request.currency());
        BillingRules.requirePeriod(request.periodStart(), request.periodEnd());
        BillingRules.requireDueAt(request.dueAt(), request.periodStart());

        Instant now = Instant.now();
        InvoiceEntity invoice = new InvoiceEntity();
        invoice.setId(UUID.randomUUID());
        invoice.setTenantId(tenantId);
        invoice.setCustomerId(customerId);
        invoice.setSubscriptionId(request.subscriptionId());
        invoice.setNumber(BillingRules.draftNumber());
        invoice.setStatus(InvoiceStatus.DRAFT);
        invoice.setCurrency(currency);
        invoice.setSubtotal(0L);
        invoice.setTotal(0L);
        invoice.setAmountPaid(0L);
        invoice.setPeriodStart(request.periodStart());
        invoice.setPeriodEnd(request.periodEnd());
        invoice.setDueAt(request.dueAt());
        invoice.setCreatedAt(now);
        invoice.setUpdatedAt(now);
        invoiceRepository.save(invoice);
        return toView(invoice);
    }

    /**
     * 租户统计：账单总数、已支付账单数与按币种拆分的已支付金额。
     */
    @Transactional(readOnly = true)
    public com.barezen.saas.billing.web.TenantBillingStats tenantStats(UUID tenantId) {
        if (tenantId == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE, Map.of("tenantId", "租户 ID 不能为空"));
        }
        Map<String, Long> paidByCurrency = new java.util.LinkedHashMap<>();
        for (Object[] row : invoiceRepository.sumAmountPaidByCurrency(tenantId,
                InvoiceStatus.VOID)) {
            paidByCurrency.put((String) row[0], ((Number) row[1]).longValue());
        }
        return new com.barezen.saas.billing.web.TenantBillingStats(
                invoiceRepository.countByTenantId(tenantId),
                invoiceRepository.countByTenantIdAndStatus(tenantId, InvoiceStatus.PAID),
                paidByCurrency);
    }

    /**
     * 近 N 天账单趋势，缺失日期补零。
     */
    @Transactional(readOnly = true)
    public List<com.barezen.saas.billing.web.InvoiceTrendPoint> trends(UUID tenantId, int days) {
        if (tenantId == null) {
            throw new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                    INVALID_ARGUMENT_MESSAGE, Map.of("tenantId", "租户 ID 不能为空"));
        }
        int safeDays = Math.min(Math.max(days, 1), 90);
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.LocalDate today = java.time.LocalDate.now(zone);
        java.time.LocalDate firstDay = today.minusDays(safeDays - 1L);
        Instant from = firstDay.atStartOfDay(zone).toInstant();
        Instant to = today.plusDays(1).atStartOfDay(zone).toInstant();
        Map<String, Map<java.time.LocalDate, com.barezen.saas.billing.web.InvoiceTrendPoint>>
                byCurrency = new java.util.TreeMap<>();
        for (Object[] row : invoiceRepository.dailyTotals(tenantId, from, to)) {
            java.time.LocalDate day = toLocalDate(row[0]);
            String currency = row[1] == null ? "CNY" : row[1].toString();
            byCurrency.computeIfAbsent(currency, ignored -> new java.util.HashMap<>())
                    .put(day, new com.barezen.saas.billing.web.InvoiceTrendPoint(day,
                            currency,
                            ((Number) row[2]).longValue(),
                            ((Number) row[3]).longValue(),
                            ((Number) row[4]).longValue()));
        }
        if (byCurrency.isEmpty()) {
            byCurrency.put("CNY", Map.of());
        }
        List<com.barezen.saas.billing.web.InvoiceTrendPoint> series =
                new java.util.ArrayList<>(safeDays * byCurrency.size());
        for (Map.Entry<String, Map<java.time.LocalDate,
                com.barezen.saas.billing.web.InvoiceTrendPoint>> entry : byCurrency.entrySet()) {
            for (java.time.LocalDate day = firstDay; !day.isAfter(today); day = day.plusDays(1)) {
                series.add(entry.getValue().getOrDefault(day,
                        new com.barezen.saas.billing.web.InvoiceTrendPoint(day,
                                entry.getKey(), 0, 0, 0)));
            }
        }
        return series;
    }

    private static java.time.LocalDate toLocalDate(Object value) {
        if (value instanceof java.time.LocalDate date) {
            return date;
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate();
        }
        if (value instanceof java.time.OffsetDateTime dateTime) {
            return dateTime.toLocalDate();
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().toLocalDate();
        }
        throw new IllegalStateException("无法识别的日期类型: " + value);
    }

    /**
     * 按 ID 查询账单，包含明细。
     */
    @Transactional(readOnly = true)
    public InvoiceView findInvoiceById(UUID invoiceId) {
        return toView(requireInvoice(invoiceId));
    }

    /**
     * 按客户分页查询账单，按创建时间倒序。
     */
    @Transactional(readOnly = true)
    public Page<InvoiceView> listInvoicesByCustomer(UUID customerId, int page, int size) {
        UUID requiredCustomerId = requireId(customerId, "customerId", "客户 ID");
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return invoiceRepository.findByCustomerIdOrderByCreatedAtDesc(requiredCustomerId,
                        PageRequest.of(Math.max(page, 0), safeSize))
                .map(this::toView);
    }

    /**
     * 按租户与客户分页查询账单，开放 API 使用数据库分页。
     */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<InvoiceView> pageInvoicesByCustomerAndTenant(
            UUID customerId, UUID tenantId, int page, int size) {
        UUID requiredCustomerId = requireId(customerId, "customerId", "客户 ID");
        UUID requiredTenantId = requireId(tenantId, "tenantId", "租户 ID");
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return invoiceRepository
                .findByTenantIdAndCustomerIdOrderByCreatedAtDesc(
                        requiredTenantId, requiredCustomerId,
                        org.springframework.data.domain.PageRequest.of(
                                Math.max(page, 0), safeSize))
                .map(this::toView);
    }

    /**
     * 按正式编号查询账单。
     */
    @Transactional(readOnly = true)
    public InvoiceView findInvoiceByNumber(String rawNumber) {
        String number = rawNumber == null ? "" : rawNumber.trim();
        if (number.isEmpty()) {
            throw invalid("number", "账单编号不能为空");
        }
        return invoiceRepository.findByNumber(number)
                .map(this::toView)
                .orElseThrow(BillingService::invoiceNotFound);
    }

    /**
     * 向草稿账单添加明细。
     */
    @Transactional
    public InvoiceView addLine(UUID invoiceId, AddInvoiceLineRequest request) {
        InvoiceEntity invoice = requireInvoiceForUpdate(invoiceId);
        requireEditable(invoice);
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        String description = BillingRules.requireDescription(request.description());
        int quantity = BillingRules.requireQuantity(request.quantity());
        long unitAmount = BillingRules.requireUnitAmount(request.unitAmount());
        long amount = BillingRules.multiplyAmount(quantity, unitAmount);

        InvoiceLineEntity line = new InvoiceLineEntity();
        line.setId(UUID.randomUUID());
        line.setInvoiceId(invoice.getId());
        line.setDescription(description);
        line.setQuantity(quantity);
        line.setUnitAmount(unitAmount);
        line.setAmount(amount);
        line.setCreatedAt(Instant.now());
        invoiceLineRepository.save(line);

        // 草稿阶段同步刷新合计，定稿时以此为基准生成正式账单
        long subtotal = 0L;
        for (InvoiceLineEntity item : linesOf(invoice.getId())) {
            subtotal = BillingRules.addAmount(subtotal, item.getAmount());
        }
        invoice.setSubtotal(subtotal);
        invoice.setTotal(subtotal);
        invoice.setUpdatedAt(Instant.now());
        invoiceRepository.save(invoice);
        return toView(invoice);
    }

    /**
     * 删除草稿账单的明细。
     */
    @Transactional
    public void deleteLine(UUID invoiceId, UUID lineId) {
        InvoiceEntity invoice = requireInvoiceForUpdate(invoiceId);
        requireEditable(invoice);
        UUID requiredLineId = requireId(lineId, "lineId", "明细 ID");
        InvoiceLineEntity line = invoiceLineRepository
                .findByIdAndInvoiceId(requiredLineId, invoice.getId())
                .orElseThrow(BillingService::lineNotFound);
        invoiceLineRepository.delete(line);
        long subtotal = 0L;
        for (InvoiceLineEntity remaining : linesOf(invoice.getId())) {
            subtotal = BillingRules.addAmount(subtotal, remaining.getAmount());
        }
        invoice.setSubtotal(subtotal);
        invoice.setTotal(subtotal);

        invoice.setUpdatedAt(Instant.now());
        invoiceRepository.save(invoice);
    }

    /**
     * 定稿草稿账单：要求至少一行，计算金额并生成正式编号。
     */
    @Transactional
    public InvoiceView finalizeInvoice(UUID invoiceId) {
        InvoiceEntity invoice = requireInvoiceForUpdate(invoiceId);
        if (!BillingRules.canFinalize(invoice.getStatus())) {
            throw statusConflict("只有草稿账单可以定稿");
        }
        List<InvoiceLineEntity> lines = linesOf(invoice.getId());
        if (lines.isEmpty()) {
            throw invalid("lines", "账单至少需要一条明细才能定稿");
        }

        long subtotal = 0L;
        for (InvoiceLineEntity line : lines) {
            subtotal = BillingRules.addAmount(subtotal, line.getAmount());
        }

        invoice.setSubtotal(subtotal);
        invoice.setTotal(subtotal);
        invoice.setNumber(nextInvoiceNumber(invoice.getPeriodStart()));
        invoice.setStatus(InvoiceStatus.OPEN);
        invoice.setUpdatedAt(Instant.now());
        invoiceRepository.save(invoice);
        return toView(invoice, lines);
    }

    /**
     * 登记付款。累计付款不得超过账单总额，达到总额时标记为已付款。
     */
    @Transactional
    public InvoiceView markPaid(UUID invoiceId, MarkInvoicePaidRequest request) {
        InvoiceEntity invoice = requireInvoiceForUpdate(invoiceId);
        if (!BillingRules.canPay(invoice.getStatus())) {
            throw statusConflict("只有开放或已付款的账单可以登记付款");
        }
        if (request == null) {
            throw invalid("request", "请求体不能为空");
        }
        long amount = BillingRules.requirePaymentAmount(request.amount());
        long amountPaid = BillingRules.addAmount(invoice.getAmountPaid(), amount);
        if (amountPaid > invoice.getTotal()) {
            throw invalid("amount", "累计付款不能超过账单总额");
        }

        invoice.setAmountPaid(amountPaid);
        invoice.setStatus(BillingRules.paymentStatus(invoice.getTotal(), amountPaid));
        invoice.setUpdatedAt(Instant.now());
        invoiceRepository.save(invoice);
        return toView(invoice);
    }

    /**
     * 作废草稿或开放的账单。
     */
    @Transactional
    public InvoiceView voidInvoice(UUID invoiceId) {
        InvoiceEntity invoice = requireInvoiceForUpdate(invoiceId);
        if (!BillingRules.canVoid(invoice.getStatus())) {
            throw statusConflict("只有草稿或开放的账单可以作废");
        }
        if (invoice.getAmountPaid() > 0) {
            throw statusConflict("已登记付款的账单不能作废，请先处理退款");
        }
        invoice.setStatus(InvoiceStatus.VOID);
        invoice.setUpdatedAt(Instant.now());
        invoiceRepository.save(invoice);
        return toView(invoice);
    }

    private String nextInvoiceNumber(Instant periodStart) {
        String period = BillingRules.periodKey(periodStart);
        InvoiceCounterEntity counter = invoiceCounterRepository
                .findByPeriodForUpdate(period)
                .orElse(null);
        if (counter == null) {
            try {
                invoiceCounterInitializer.ensureExists(period);
            } catch (DataIntegrityViolationException ignored) {
                // 并发初始化时另一个事务已插入，下面重新加锁读取
            }
            counter = invoiceCounterRepository.findByPeriodForUpdate(period)
                    .orElseThrow(() -> new BareZenException(CommonErrorCode.INTERNAL_ERROR,
                            "账单编号计数器初始化失败", Map.of("period", period)));
        }
        counter.setNextValue(counter.getNextValue() + 1);
        invoiceCounterRepository.saveAndFlush(counter);
        return BillingRules.invoiceNumber(period, counter.getNextValue());
    }

    private void requireEditable(InvoiceEntity invoice) {
        if (!BillingRules.canEditLines(invoice.getStatus())) {
            throw statusConflict("只有草稿账单可以修改明细");
        }
    }

    private InvoiceEntity requireInvoice(UUID invoiceId) {
        return invoiceRepository.findById(requireId(invoiceId, "invoiceId", "账单 ID"))
                .orElseThrow(BillingService::invoiceNotFound);
    }

    private InvoiceEntity requireInvoiceForUpdate(UUID invoiceId) {
        return invoiceRepository.findByIdForUpdate(requireId(invoiceId, "invoiceId", "账单 ID"))
                .orElseThrow(BillingService::invoiceNotFound);
    }

    private List<InvoiceLineEntity> linesOf(UUID invoiceId) {
        return invoiceLineRepository.findByInvoiceIdOrderByCreatedAtAscIdAsc(invoiceId);
    }

    private InvoiceView toView(InvoiceEntity invoice) {
        return toView(invoice, linesOf(invoice.getId()));
    }

    private InvoiceView toView(InvoiceEntity invoice, List<InvoiceLineEntity> lines) {
        return new InvoiceView(invoice.getId(), invoice.getTenantId(), invoice.getCustomerId(),
                invoice.getSubscriptionId(), invoice.getNumber(), invoice.getStatus().name(),
                invoice.getCurrency(), invoice.getSubtotal(), invoice.getTotal(),
                invoice.getAmountPaid(), invoice.getPeriodStart(), invoice.getPeriodEnd(),
                invoice.getDueAt(), invoice.getCreatedAt(), invoice.getUpdatedAt(),
                lines.stream().map(BillingService::toView).toList());
    }

    private static InvoiceLineView toView(InvoiceLineEntity line) {
        return new InvoiceLineView(line.getId(), line.getDescription(), line.getQuantity(),
                line.getUnitAmount(), line.getAmount(), line.getCreatedAt());
    }

    private static UUID requireId(UUID id, String field, String label) {
        if (id == null) {
            throw invalid(field, label + "不能为空");
        }
        return id;
    }

    private static BareZenException invoiceNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "账单不存在", Map.of("id", "账单不存在"));
    }

    private static BareZenException lineNotFound() {
        return new BareZenException(CommonErrorCode.NOT_FOUND,
                "账单明细不存在", Map.of("lineId", "账单明细不存在"));
    }

    private static BareZenException statusConflict(String hint) {
        return new BareZenException(CommonErrorCode.CONFLICT,
                STATUS_CONFLICT_MESSAGE, Map.of("status", hint));
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}