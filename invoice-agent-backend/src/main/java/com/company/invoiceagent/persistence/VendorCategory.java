package com.company.invoiceagent.persistence;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Running count of approved invoices per (vendor, category) pair. Forms the learned
 * history that the category-anomaly check compares against; populated only by
 * {@code CategoryLearningService} for approved invoices.
 */
@Entity
@Table(name = "vendor_categories", uniqueConstraints = @UniqueConstraint(columnNames = {"vendor_key", "category"}))
@Getter @Setter @NoArgsConstructor
public class VendorCategory {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Long id;
    @Column(name = "vendor_key", nullable = false) private String vendorKey;
    @Column(nullable = false) private String category;
    private long approvedCount;
    private Instant updatedAt;
}
