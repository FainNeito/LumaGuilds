package net.lumalyte.lg.interaction.menus.bedrock

import net.lumalyte.lg.application.persistence.BankSettingsRepository
import net.lumalyte.lg.domain.entities.BankSettings
import java.util.UUID

/** Applies validated, authorized Bedrock form values without discarding unrelated bank settings. */
class BedrockBankSettingsEditor(
    private val repository: BankSettingsRepository,
    private val maxInterestRate: () -> Double = { BankSettings.MAX_INTEREST_RATE },
    private val canManageSettings: (UUID) -> Boolean = { false }
) {
    fun saveBudgets(guildId: UUID, monthly: String, weekly: String, daily: String): Boolean {
        if (!canManageSettings(guildId)) return false
        val monthlyValue = monthly.toNonnegativeInt() ?: return false
        val weeklyValue = weekly.toNonnegativeInt() ?: return false
        val dailyValue = daily.toNonnegativeInt() ?: return false
        val current = repository.getByGuildId(guildId) ?: BankSettings(guildId)
        return repository.upsert(
            current.copy(
                monthlyBudget = monthlyValue,
                weeklyBudget = weeklyValue,
                dailyBudget = dailyValue
            )
        )
    }

    fun saveAutomation(
        guildId: UUID,
        scheduledDeposits: Boolean,
        autoRewards: Boolean,
        recurringPayments: Boolean,
        interestPercent: String
    ): Boolean {
        if (!canManageSettings(guildId)) return false
        val interestRate = interestPercent.toInterestRate() ?: return false
        val current = repository.getByGuildId(guildId) ?: BankSettings(guildId)
        return repository.upsert(
            current.copy(
                scheduledDepositsEnabled = scheduledDeposits,
                autoRewardsEnabled = autoRewards,
                recurringPaymentsEnabled = recurringPayments,
                interestRate = interestRate
            )
        )
    }

    fun saveInterestRate(guildId: UUID, interestPercent: String): Boolean {
        if (!canManageSettings(guildId)) return false
        val interestRate = interestPercent.toInterestRate() ?: return false
        val current = repository.getByGuildId(guildId) ?: BankSettings(guildId)
        return repository.upsert(current.copy(interestRate = interestRate))
    }

    fun saveSecurity(guildId: UUID, dualAuthThreshold: String): Boolean {
        if (!canManageSettings(guildId)) return false
        val threshold = dualAuthThreshold.toNonnegativeInt() ?: return false
        val current = repository.getByGuildId(guildId) ?: BankSettings(guildId)
        return repository.upsert(current.copy(dualAuthThreshold = threshold))
    }

    fun saveAutoDeposit(guildId: UUID, enabled: Boolean): Boolean {
        if (!canManageSettings(guildId)) return false
        val current = repository.getByGuildId(guildId) ?: BankSettings(guildId)
        return repository.upsert(current.copy(scheduledDepositsEnabled = enabled))
    }

    private fun String.toInterestRate(): Double? =
        trim().toDoubleOrNull()?.let { BankSettings.interestRateToSave(it / 100.0, maxInterestRate()) }

    private fun String.toNonnegativeInt(): Int? = trim().toIntOrNull()?.takeIf { it >= 0 }
}