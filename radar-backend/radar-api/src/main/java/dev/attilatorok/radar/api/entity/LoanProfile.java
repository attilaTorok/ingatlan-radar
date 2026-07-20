package dev.attilatorok.radar.api.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * A saved loan planning profile.
 *
 * <p>Stores the user's named loan configuration so it can be reloaded across sessions
 * and applied to property listings without re-entering all parameters.
 *
 * <p>The selected loan components are persisted as a JSON array in {@link #componentsJson}.
 * The property price stored here is informational; when the profile is applied to a listing
 * the listing's actual price is used instead.
 */
@Entity
@Table(name = "loan_profiles")
@Getter
@Setter
@NoArgsConstructor
public class LoanProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** User-defined label, e.g. "CSOK + Babaváró – 80 M ház". */
    @Column(nullable = false)
    private String name;

    /** Property price used during planning (HUF). Not used when applied to a listing. */
    @Column(name = "property_price", precision = 18, scale = 0)
    private BigDecimal propertyPrice;

    /** Down-payment / own contribution (HUF). */
    @Column(name = "own_contribution", precision = 18, scale = 0)
    private BigDecimal ownContribution;

    /** Net monthly household income (HUF) – used for JTM check. */
    @Column(name = "net_monthly_income", precision = 18, scale = 0)
    private BigDecimal netMonthlyIncome;

    /** Free-text notes. */
    @Column(columnDefinition = "TEXT")
    private String notes;

    /** Whether renovation cost (10 %) and transfer tax (4 %) were included. */
    @Column(name = "include_renovation_costs", nullable = false)
    private boolean includeRenovationCosts;

    /**
     * JSON array of {@code LoanComponentRequest} objects, serialized by the service layer.
     * Stored as TEXT; parsed back by the service on read.
     */
    @Column(name = "components_json", columnDefinition = "TEXT", nullable = false)
    private String componentsJson = "[]";

    @Column(name = "saved_at", nullable = false)
    private LocalDateTime savedAt = LocalDateTime.now();

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt = LocalDateTime.now();
}

