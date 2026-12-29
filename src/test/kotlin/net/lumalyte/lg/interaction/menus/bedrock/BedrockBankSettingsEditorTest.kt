package net.lumalyte.lg.interaction.menus.bedrock

import net.lumalyte.lg.application.persistence.BankSettingsRepository
import net.lumalyte.lg.domain.entities.BankSettings
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BedrockBankSettingsEditorTest {
    private val guildId = UUID.randomUUID()

    @Test
    fun `budget save persists nonnegative limits and preserves automation settings`() {
        val repository = RecordingRepository(
            BankSettings(guildId, scheduledDepositsEnabled = true, interestRate = 0.03)
        )
        val editor = BedrockBankSettingsEditor(repository) { true }

        val result = editor.saveBudgets(guildId, "12000", "3000", "750")

        assertTrue(result)
        assertEquals(12000, repository.saved?.monthlyBudget)
        assertEquals(3000, repository.saved?.weeklyBudget)
        assertEquals(750, repository.saved?.dailyBudget)
        assertTrue(repository.saved?.scheduledDepositsEnabled == true)
        assertEquals(0.03, repository.saved?.interestRate)
    }

    @Test
    fun `budget save rejects negative or nonnumeric values without writing`() {
        val repository = RecordingRepository(BankSettings(guildId))
        val editor = BedrockBankSettingsEditor(repository) { true }

        assertFalse(editor.saveBudgets(guildId, "100", "-1", "25"))
        assertFalse(editor.saveBudgets(guildId, "nope", "50", "25"))
        assertEquals(null, repository.saved)
    }

    @Test
    fun `automation save converts percent to fraction and persists toggles`() {
        val repository = RecordingRepository(BankSettings(guildId, monthlyBudget = 42000))
        val editor = BedrockBankSettingsEditor(repository) { true }

        val result = editor.saveAutomation(guildId, true, false, true, "1.5")

        assertTrue(result)
        assertTrue(repository.saved?.scheduledDepositsEnabled == true)
        assertFalse(repository.saved?.autoRewardsEnabled == true)
        assertTrue(repository.saved?.recurringPaymentsEnabled == true)
        assertEquals(0.015, repository.saved?.interestRate)
        assertEquals(42000, repository.saved?.monthlyBudget)
    }

    @Test
    fun `interest-only save preserves retained legacy automation flags`() {
        val repository = RecordingRepository(
            BankSettings(
                guildId,
                scheduledDepositsEnabled = true,
                autoRewardsEnabled = false,
                recurringPaymentsEnabled = true,
                interestRate = 0.01
            )
        )
        val editor = BedrockBankSettingsEditor(repository) { true }

        assertTrue(editor.saveInterestRate(guildId, "1.5"))
        assertEquals(0.015, repository.saved?.interestRate)
        assertTrue(repository.saved?.scheduledDepositsEnabled == true)
        assertFalse(repository.saved?.autoRewardsEnabled == true)
        assertTrue(repository.saved?.recurringPaymentsEnabled == true)
    }

    @Test
    fun `interest above the maximum is rejected without writing`() {
        val repository = RecordingRepository(BankSettings(guildId))
        val editor = BedrockBankSettingsEditor(repository) { true }

        assertFalse(editor.saveInterestRate(guildId, "2.1"))
        assertFalse(editor.saveInterestRate(guildId, "100"))
        assertFalse(editor.saveAutomation(guildId, true, true, true, "100"))
        assertEquals(null, repository.saved)
        assertTrue(editor.saveInterestRate(guildId, "2"))
    }

    @Test
    fun `interest is limited to the configured rate (REQ-317)`() {
        val repository = RecordingRepository(BankSettings(guildId))
        val editor = BedrockBankSettingsEditor(repository, maxInterestRate = { 0.005 }) { true }

        assertFalse(editor.saveInterestRate(guildId, "0.6"))
        assertFalse(editor.saveInterestRate(guildId, "2"))
        assertFalse(editor.saveInterestRate(guildId, "-1"))
        assertFalse(editor.saveInterestRate(guildId, "NaN"))
        assertEquals(null, repository.saved)
        assertTrue(editor.saveInterestRate(guildId, "0.2"))
        assertEquals(0.002, repository.saved?.interestRate)
        assertTrue(editor.saveInterestRate(guildId, "0"))
        assertEquals(0.0, repository.saved?.interestRate)
    }

    @Test
    fun `choosing the highest rate keeps following the configured rate (REQ-317)`() {
        for (configured in listOf(0.005, 0.007, 0.0123)) {
            val repository = RecordingRepository(BankSettings(guildId, interestRate = 0.001))
            val editor = BedrockBankSettingsEditor(repository, maxInterestRate = { configured }) { true }

            assertTrue(editor.saveInterestRate(guildId, BankSettings.formatPercent(configured)))
            assertEquals(BankSettings.MAX_INTEREST_RATE, repository.saved?.interestRate)
        }
    }

    @Test
    fun `percentages are shown without rounding noise`() {
        assertEquals("0.5", BankSettings.formatPercent(0.005))
        assertEquals("0.7", BankSettings.formatPercent(0.007))
        assertEquals("2", BankSettings.formatPercent(0.02))
        assertEquals("0", BankSettings.formatPercent(0.0))
    }

    @Test
    fun `security save persists a nonnegative dual auth threshold`() {
        val repository = RecordingRepository(BankSettings(guildId))
        val editor = BedrockBankSettingsEditor(repository) { true }

        assertTrue(editor.saveSecurity(guildId, "2500"))
        assertEquals(2500, repository.saved?.dualAuthThreshold)
        repository.saved = null
        assertFalse(editor.saveSecurity(guildId, "-1"))
        assertEquals(null, repository.saved)
    }

    @Test
    fun `auto deposit save persists both enabled and disabled states`() {
        val repository = RecordingRepository(BankSettings(guildId, scheduledDepositsEnabled = true))
        val editor = BedrockBankSettingsEditor(repository) { true }

        assertTrue(editor.saveAutoDeposit(guildId, false))
        assertFalse(repository.saved?.scheduledDepositsEnabled == true)
    }

    @Test
    fun `unauthorized editor fails closed without writing`() {
        val repository = RecordingRepository(BankSettings(guildId))
        val editor = BedrockBankSettingsEditor(repository) { false }

        assertFalse(editor.saveAutoDeposit(guildId, true))
        assertFalse(editor.saveBudgets(guildId, "100", "50", "25"))
        assertFalse(editor.saveAutomation(guildId, true, true, true, "1.5"))
        assertFalse(editor.saveInterestRate(guildId, "1.5"))
        assertFalse(editor.saveSecurity(guildId, "2500"))
        assertEquals(null, repository.saved)
    }

    private class RecordingRepository(private val current: BankSettings?) : BankSettingsRepository {
        var saved: BankSettings? = null

        override fun getByGuildId(guildId: UUID): BankSettings? = current

        override fun upsert(settings: BankSettings): Boolean {
            saved = settings
            return true
        }
    }
}
