package dev.attilatorok.radar.savings.entity;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Singleton record that captures the user's current financial baseline for
 * savings projection calculations.
 *
 * <h2>How bond face values interact</h2>
 * <p>{@link #currentSavings} is the user's <em>total liquid savings today</em>
 * and intentionally <b>already includes</b> any bond face values.  When
 * projecting forward, only the bond <em>interest</em> is added – never the
 * principal – to avoid double-counting.</p>
 *
 * <p>There is exactly one row in this table (id = 1). The service always
 * upserts to that row.</p>
 */
@Entity
@Table(name = "savings_profiles")
@Getter
@Setter
@NoArgsConstructor
public class SavingsProfile {

    /** Fixed singleton ID – there is always exactly one profile. */
    @Id
    private Long id = 1L;

    /**
     * Total liquid savings available today (HUF).
     * This number must already include the face values of any bonds you hold,
     * because the projection only adds bond <em>interest</em> on top of this.
     */
    @Column(name = "current_savings", precision = 18, scale = 0)
    private BigDecimal currentSavings;

    /**
     * How much you save from your salary every month (HUF).
     * The projection multiplies this by the number of full months between
     * now and the target date (current month excluded).
     */
    @Column(name = "monthly_contribution", precision = 18, scale = 0)
    private BigDecimal monthlyContribution;

    /**
     * Partner (e.g. girlfriend) one-time lump-sum contribution (HUF).
     * Added once to the projection total.
     */
    @Column(name = "partner_contribution", precision = 18, scale = 0)
    private BigDecimal partnerContribution;

    /**
     * Fundamenta savings contract payout (HUF).
     * Added once to the projection total.
     */
    @Column(name = "fundamenta_amount", precision = 18, scale = 0)
    private BigDecimal fundamentaAmount;

    /** Applicant age in years. Default 30 when unset. */
    @Column(name = "applicant_age")
    private Integer applicantAge;

    /** Partner age in years. Default 26 when unset. */
    @Column(name = "partner_age")
    private Integer partnerAge;

    /**
     * Current marital status. Loan simulations can assume marriage at purchase
     * without overwriting this saved value.
     */
    @JsonProperty("isMarried")
    @Column(name = "is_married")
    private Boolean isMarried;

    @Column(name = "existing_children")
    private Integer existingChildren;

    /** Planned children, constrained to 0–3. */
    @Column(name = "planned_children")
    private Integer plannedChildren;

    /** True when the purchase would be the household's first home. */
    @JsonProperty("isFirstHome")
    @Column(name = "is_first_home")
    private Boolean isFirstHome;

    /** Combined net monthly household income (HUF), used for JTM. */
    @Column(name = "net_household_income", precision = 18, scale = 0)
    private BigDecimal netHouseholdIncome;

    /** Existing monthly loan repayments (HUF). */
    @Column(name = "existing_monthly_debt", precision = 18, scale = 0)
    private BigDecimal existingMonthlyDebt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}

