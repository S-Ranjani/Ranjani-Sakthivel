package com.company.invoiceagent.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

/**
 * Spring Data JPA repository for {@link VendorCategory} rows. Read by
 * {@code CategoryAnomalyTool} and written by {@code CategoryLearningService}.
 */
public interface VendorCategoryRepository extends JpaRepository<VendorCategory, Long> {

    /** Returns all learned categories for a vendor, most-approved first. */
    List<VendorCategory> findByVendorKeyOrderByApprovedCountDesc(String vendorKey);

    /** Looks up the learned record for a specific vendor/category pair. */
    Optional<VendorCategory> findByVendorKeyAndCategory(String vendorKey, String category);
}
