package org.ian.trainingdummy.platform.combat

import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.world.damagesource.DamageSource
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.projectile.AbstractArrow
import net.minecraft.world.entity.projectile.Projectile
import net.minecraft.world.item.AxeItem
import net.minecraft.world.item.BowItem
import net.minecraft.world.item.CrossbowItem
import net.minecraft.world.item.HoeItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.MaceItem
import net.minecraft.world.item.ProjectileWeaponItem
import net.minecraft.world.item.SwordItem
import net.minecraft.world.item.TridentItem
import org.ian.trainingdummy.core.engine.RankingEngine
import org.ian.trainingdummy.core.model.WeaponDescriptor

/**
 * Extracts normalized weapon metadata and relevant vanilla/modded weapon ItemTags for ranking filters,
 * filtering out utility/enchantable/armor noise tags.
 */
object WeaponClassifier {

    fun resolveWeaponStack(source: DamageSource): ItemStack {
        val fromSource = source.weaponItem
        if (fromSource != null && !fromSource.isEmpty) {
            return fromSource
        }
        val direct = source.directEntity
        if (direct is AbstractArrow) {
            val arrowWeapon = direct.weaponItem
            if (arrowWeapon != null && !arrowWeapon.isEmpty) {
                return arrowWeapon
            }
        }
        val attacker = source.entity
        if (attacker is LivingEntity) {
            val weapon = attacker.weaponItem
            if (!weapon.isEmpty) return weapon
            val main = attacker.mainHandItem
            if (!main.isEmpty) return main
        }
        return ItemStack.EMPTY
    }

    fun classify(
        stack: ItemStack,
        source: DamageSource,
        registries: HolderLookup.Provider? = null
    ): WeaponDescriptor {
        val isRangedHit = source.directEntity is Projectile ||
            stack.item is ProjectileWeaponItem ||
            stack.item is TridentItem

        if (stack.isEmpty) {
            val direct = source.directEntity
            if (direct is Projectile) {
                val projId = BuiltInRegistries.ENTITY_TYPE.getKey(direct.type).toString()
                return WeaponDescriptor(
                    itemId = projId,
                    displayName = direct.type.description.string,
                    categories = setOf("projectiles"),
                    isRanged = true
                )
            }
            return WeaponDescriptor.UNARMED
        }

        val itemId = BuiltInRegistries.ITEM.getKey(stack.item).toString()
        val displayName = stack.hoverName.string
        val categories = linkedSetOf<String>()

        // Collect relevant weapon ItemTags only (excludes enchantable/*, vanishing, durability, breaks_decorated_pots, etc.)
        stack.tags.forEach { tagKey ->
            val raw = tagKey.location().toString()
            val clean = RankingEngine.cleanWeaponTag(raw)
            if (clean != null) {
                categories.add(clean)
            }
        }

        // Semantic fallbacks for standard weapon classes
        when (stack.item) {
            is SwordItem -> categories.add("swords")
            is AxeItem -> categories.add("axes")
            is HoeItem -> categories.add("hoes")
            is MaceItem -> categories.add("mace")
            is BowItem -> categories.add("bows")
            is CrossbowItem -> categories.add("crossbows")
            is TridentItem -> categories.add("tridents")
        }
        if (isRangedHit) {
            categories.add("projectiles")
        }

        val descriptor = WeaponDescriptor(
            itemId = itemId,
            displayName = displayName,
            categories = categories,
            isRanged = isRangedHit
        )
        return WeaponStackCodec.attachItemStack(descriptor, stack, registries)
    }
}
