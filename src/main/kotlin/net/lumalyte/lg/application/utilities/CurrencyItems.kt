package net.lumalyte.lg.application.utilities

import org.bukkit.Material
import org.bukkit.enchantments.Enchantment
import org.bukkit.inventory.ItemFlag
import org.bukkit.inventory.ItemStack

/**
 * Decides which items count as physical currency (REQ-315).
 *
 * Plain items count, and so does the gold EnthusiaVotes gives out, which only adds a hidden Unbreaking I for its glint.
 * Anything else on the item (name, lore, model, custom data, other enchantments) makes it somebody's special item.
 */
object CurrencyItems {
    fun isCurrency(item: ItemStack?, material: Material?): Boolean {
        if (item == null || material == null || item.type != material) return false
        val plain = ItemStack(material)
        if (item.isSimilar(plain)) return true

        val meta = item.itemMeta ?: return false
        if (meta.enchants != VOTE_GLINT) return false
        meta.removeEnchant(Enchantment.UNBREAKING)
        meta.removeItemFlags(ItemFlag.HIDE_ENCHANTS)
        val stripped = item.clone().apply { itemMeta = meta }
        return stripped.isSimilar(plain)
    }

    private val VOTE_GLINT by lazy { mapOf(Enchantment.UNBREAKING to 1) }
}
