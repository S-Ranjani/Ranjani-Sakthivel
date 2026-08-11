package com.company.invoiceagent.service;

import com.company.invoiceagent.model.AgentDecision;
import com.company.invoiceagent.persistence.DeliveryStatus;
import com.company.invoiceagent.persistence.InvoiceRecordRepository;
import com.company.invoiceagent.persistence.VendorCategory;
import com.company.invoiceagent.persistence.VendorCategoryRepository;
import com.company.invoiceagent.tools.CategoryAnomalyTool;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Records vendor/category associations from successfully delivered, approved invoices
 * so future submissions from the same vendor can be checked against learned history.
 */
@Service
public class CategoryLearningService {
    private final InvoiceRecordRepository records;
    private final VendorCategoryRepository categories;
    private final ReasoningTraceService trace;

    public CategoryLearningService(
            InvoiceRecordRepository records,
            VendorCategoryRepository categories,
            ReasoningTraceService trace) {
        this.records = records;
        this.categories = categories;
        this.trace = trace;
    }

    /**
     * Updates the vendor/category learning table for a record, if it is eligible.
     * A record is only learned once, and only if it was approved and its delivery succeeded.
     *
     * @param recordId id of the invoice record to learn from
     */
    @Transactional
    public void learn(UUID recordId) {
        var record = records.findById(recordId).orElseThrow();
        if (record.getOutcome() != AgentDecision.Outcome.APPROVED
                || record.getDeliveryStatus() != DeliveryStatus.SUCCEEDED
                || record.isCategoryLearned()
                || record.getCategory() == null
                || record.getVendor() == null) {
            return;
        }
        String vendorKey = CategoryAnomalyTool.normalizeVendor(record.getVendor());
        String category = CategoryAnomalyTool.normalizeCategory(record.getCategory());
        VendorCategory entry = categories.findByVendorKeyAndCategory(vendorKey, category)
                .orElseGet(VendorCategory::new);
        entry.setVendorKey(vendorKey);
        entry.setCategory(category);
        entry.setApprovedCount(entry.getApprovedCount() + 1);
        entry.setUpdatedAt(Instant.now());
        categories.save(entry);
        record.setCategoryLearned(true);
        records.save(record);
        trace.record(recordId, "CATEGORY_LEARNED", Map.of("category", category));
    }
}
