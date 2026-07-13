package dev.attilatorok.radar.savings.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * A single állampapír (government bond) holding.
 * Each row represents one purchase of one bond series.
 */
@Entity
@Table(name = "savings_bonds")
@Getter
@Setter
@NoArgsConstructor
public class SavingsBond {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Human-readable label, e.g. "MÁP Plusz tranche 3". */
    private String name;

    /**
     * Bond series identifier, e.g. {@code MAP_PLUS}, {@code PMÁP}, {@code BMÁP}.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "bond_type", nullable = false)
    private BondType bondType;

    @Column(name = "purchase_date", nullable = false)
    private LocalDate purchaseDate;

    /** Interest accrual starts from this date (may differ from purchaseDate). */
    @Column(nullable = false)
    private LocalDate bondStartingDate;

    @Column(name = "maturity_date", nullable = false)
    private LocalDate maturityDate;

    /**
     * Total bond duration in months. Used together with {@link #interestStepMonths}
     * to derive the number of interest steps (e.g. 60 months / 12 = 5 steps for MAP_Plus).
     */
    @Column(name = "duration_months")
    private Integer durationMonths;

    /** Amount invested (HUF). */
    @Column(name = "face_value", nullable = false, precision = 18, scale = 0)
    private BigDecimal faceValue;

    /**
     * Annual interest rate for flat-rate bonds, e.g. {@code 12.5} for 12.5 %.
     * Leave null when using stepped interest ({@link #startingInterestRatePercent} /
     * {@link #endingInterestRatePercent}).
     */
    @Column(name = "interest_rate_percent", precision = 6, scale = 3)
    private BigDecimal interestRatePercent;

    // ── Stepped / escalating interest (MAP_Plus, PMÁP style) ─────────────────

    /**
     * Annual interest rate for the first step period, e.g. {@code 5.50} for 5.5 %.
     * Set together with {@link #endingInterestRatePercent} and {@link #interestStepMonths}.
     */
    @Column(name = "starting_interest_rate_percent", precision = 6, scale = 3)
    private BigDecimal startingInterestRatePercent;

    /** Annual interest rate for the last step period. */
    @Column(name = "ending_interest_rate_percent", precision = 6, scale = 3)
    private BigDecimal endingInterestRatePercent;

    /**
     * Length of each interest step in months.
     * 12 for yearly-stepping bonds (MAP_Plus), 1 for monthly (DKJ).
     */
    @Column(name = "interest_step_months")
    private Integer interestStepMonths;

    // ── Early redemption ──────────────────────────────────────────────────────

    /**
     * Fee charged for early redemption, as a percentage of face value.
     * E.g. {@code 1.0} means a 1 % penalty.  {@code null} = no fee defined.
     */
    @Column(name = "early_redemption_fee_percent", precision = 6, scale = 3)
    private BigDecimal earlyRedemptionFeePercent;

    /**
     * If not null, there is a recurring free-redemption window every N months
     * starting from {@link #bondStartingDate}.
     * E.g. {@code 12} means every anniversary of the bond start date.
     */
    @Column(name = "free_redemption_period_months")
    private Integer freeRedemptionPeriodMonths;

    /**
     * Number of days the free-redemption window stays open after the anniversary.
     * E.g. {@code 5} means the window runs from anniversary to anniversary + 5 days.
     */
    @Column(name = "free_redemption_window_days")
    private Integer freeRedemptionWindowDays;

    // ── Misc ──────────────────────────────────────────────────────────────────

    /**
     * Expected total payout on maturity (HUF).
     * Can be filled in manually or computed by the service.
     */
    @Column(name = "expected_maturity_value", precision = 18, scale = 0)
    private BigDecimal expectedMaturityValue;

    private String notes;

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();
}
