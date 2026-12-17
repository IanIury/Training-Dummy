package org.ian.trainingdummy.platform.combat

import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.NbtOps
import net.minecraft.nbt.Tag
import net.minecraft.nbt.TagParser
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import org.ian.trainingdummy.core.model.WeaponDescriptor

/**
 * Bridges pure-Kotlin [WeaponDescriptor] with full NeoForge 1.21.1 [ItemStack] instances
 * preserving all DataComponents / NBT (e.g. TaCZ guns, Modern Foundry tools, custom models, enchantments)
 * via [ItemStack.OPTIONAL_CODEC].
 */
object WeaponStackCodec {

    fun encodeToTag(stack: ItemStack, registries: HolderLookup.Provider): Tag? {
        if (stack.isEmpty) return null
        val single = stack.copyWithCount(1)
        val ops = registries.createSerializationContext(NbtOps.INSTANCE)
        return ItemStack.OPTIONAL_CODEC.encodeStart(ops, single).result().orElse(null)
    }

    fun decodeFromTag(tag: Tag?, registries: HolderLookup.Provider?): ItemStack {
        if (tag == null || registries == null) return ItemStack.EMPTY
        val ops = registries.createSerializationContext(NbtOps.INSTANCE)
        return ItemStack.OPTIONAL_CODEC.parse(ops, tag).result().orElse(ItemStack.EMPTY)
    }

    fun encodeToSnbt(stack: ItemStack, registries: HolderLookup.Provider): String? {
        val tag = encodeToTag(stack, registries) ?: return null
        return tag.toString()
    }

    fun decodeFromSnbt(snbt: String?, registries: HolderLookup.Provider?): ItemStack {
        if (snbt.isNullOrBlank() || registries == null) return ItemStack.EMPTY
        return runCatching {
            val parsed = TagParser.parseTag(snbt)
            decodeFromTag(parsed, registries)
        }.getOrDefault(ItemStack.EMPTY)
    }

    fun attachItemStack(
        weapon: WeaponDescriptor,
        stack: ItemStack,
        registries: HolderLookup.Provider?
    ): WeaponDescriptor {
        if (stack.isEmpty) return weapon
        val single = stack.copyWithCount(1)
        val snbt = if (registries != null) encodeToSnbt(single, registries) else weapon.serializedStackSnbt
        return weapon.copy(serializedStackSnbt = snbt).withPlatformStack(single)
    }

    /**
     * Resolves the exact full ItemStack if stored (without falling back to a bare ID ItemStack).
     * Used for lossless network/NBT serialization.
     */
    fun resolveExactItemStack(weapon: WeaponDescriptor, registries: HolderLookup.Provider?): ItemStack {
        val cached = weapon.platformItemStack as? ItemStack
        if (cached != null && !cached.isEmpty) {
            return cached.copyWithCount(1)
        }
        val decoded = decodeFromSnbt(weapon.serializedStackSnbt, registries)
        if (!decoded.isEmpty) {
            weapon.platformItemStack = decoded
            return decoded.copyWithCount(1)
        }
        return ItemStack.EMPTY
    }

    /**
     * Resolves the best renderable ItemStack for GUI / 3D world panel rendering:
     * prefers the full component-preserving ItemStack, falling back to registry lookup only when absent.
     */
    fun resolveRenderItemStack(weapon: WeaponDescriptor, registries: HolderLookup.Provider?): ItemStack {
        val exact = resolveExactItemStack(weapon, registries)
        if (!exact.isEmpty) return exact

        val id = weapon.itemId.trim()
        if (id.isEmpty() || id == "minecraft:air") return ItemStack.EMPTY
        val rl = ResourceLocation.tryParse(id) ?: return ItemStack.EMPTY
        val itemOpt = BuiltInRegistries.ITEM.getOptional(rl)
        if (itemOpt.isPresent && itemOpt.get() != Items.AIR) {
            return ItemStack(itemOpt.get())
        }
        return when {
            id.contains("spectral_arrow") -> ItemStack(Items.SPECTRAL_ARROW)
            id.contains("arrow") -> ItemStack(Items.ARROW)
            id.contains("trident") -> ItemStack(Items.TRIDENT)
            id.contains("fireball") -> ItemStack(Items.FIRE_CHARGE)
            weapon.isRanged -> ItemStack(Items.BOW)
            else -> ItemStack.EMPTY
        }
    }
}
