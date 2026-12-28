package net.lumalyte.lg.domain.entities

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

/**
 * Per-guild bank automation, budget, and security settings (REQ-010/011/031).
 *
 * Persisted via [net.lumalyte.lg.application.persistence.BankSettingsRepository];
 * values are the menu-editable knobs, distinct from the global [net.lumalyte.lg.config.BankConfig].
 */
data class BankSettings(
    val guildId: UUID,
    var scheduledDepositsEnabled: Boolean = false,
    var autoRewardsEnabled: Boolean = true,
    var recurringPaymentsEnabled: Boolean = false,
    // Fraction per compound period the guild wants at most; the configured rate still limits it (REQ-317).
    var interestRate: Double = MAX_INTEREST_RATE,
    var dualAuthThreshold: Int = 1000,
    var monthlyBudget: Int = 10000,
    var weeklyBudget: Int = 2500,
    var dailyBudget: Int = 500,
    var lastInterestAccrual: Long = 0L // epoch millis; 0 = never accrued
) {
    companion object {
        /** Highest interest a guild can choose or be paid per compound period (REQ-312); interest is newly made gold. */
        const val MAX_INTEREST_RATE = 0.02

        // Absorbs rounding when a typed percentage is converted to a fraction.
        private const val RATE_TOLERANCE = 1e-9

        /**
         * The value to save when a guild picks [rate] while [maxRate] is the highest allowed, or null if it isn't allowed.
         * Picking the highest rate saves [MAX_INTEREST_RATE], so the guild keeps following the configured rate.
         */
        fun interestRateToSave(rate: Double, maxRate: Double): Double? = when {
            !rate.isFinite() || rate < 0.0 || rate > maxRate + RATE_TOLERANCE -> null
            rate >= maxRate - RATE_TOLERANCE -> MAX_INTEREST_RATE
            else -> rate
        }

        /** A rate fraction as a plain percentage, for example 0.005 as "0.5". */
        fun formatPercent(rate: Double): String =
            BigDecimal.valueOf(rate).movePointRight(2).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
}
