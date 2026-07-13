package dev.attilatorok.radar.savings.entity;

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

    @Column(name = "updated_at")
    private LocalDateTime updatedAt = LocalDateTime.now();
}

