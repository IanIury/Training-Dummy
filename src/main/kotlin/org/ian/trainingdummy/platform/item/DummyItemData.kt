package org.ian.trainingdummy.platform.item

import com.mojang.serialization.Codec
import com.mojang.serialization.codecs.RecordCodecBuilder
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.world.item.ItemStack
import org.ian.trainingdummy.core.config.DummyConfig
import org.ian.trainingdummy.core.model.CombatMode
import org.ian.trainingdummy.core.model.DummyTier
import org.ian.trainingdummy.core.model.EntityMimicryProfile
import org.ian.trainingdummy.platform.network.PayloadCodecs

data class CurioStackRecord(
    val slotType: String,
    val slotIndex: Int,
    val stack: ItemStack,
    val cosmeticStack: ItemStack = ItemStack.EMPTY,
    val renders: Boolean = true,
    val hasCosmetic: Boolean = true
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CurioStackRecord) return false
        return slotType == other.slotType &&
            slotIndex == other.slotIndex &&
            ItemStack.matches(stack, other.stack) &&
            ItemStack.matches(cosmeticStack, other.cosmeticStack) &&
            renders == other.renders &&
            hasCosmetic == other.hasCosmetic
    }

    override fun hashCode(): Int {
        var result = slotType.hashCode()
        result = 31 * result + slotIndex
        result = 31 * result + ItemStack.hashItemAndComponents(stack)
        result = 31 * result + ItemStack.hashItemAndComponents(cosmeticStack)
        result = 31 * result + renders.hashCode()
        result = 31 * result + hasCosmetic.hashCode()
        return result
    }

    companion object {
        val CODEC: Codec<CurioStackRecord> = RecordCodecBuilder.create { inst ->
            inst.group(
                Codec.STRING.fieldOf("slot_type").forGetter(CurioStackRecord::slotType),
                Codec.INT.fieldOf("slot_index").forGetter(CurioStackRecord::slotIndex),
                ItemStack.OPTIONAL_CODEC.fieldOf("stack").forGetter(CurioStackRecord::stack),
                ItemStack.OPTIONAL_CODEC.optionalFieldOf("cosmetic_stack", ItemStack.EMPTY).forGetter(CurioStackRecord::cosmeticStack),
                Codec.BOOL.optionalFieldOf("renders", true).forGetter(CurioStackRecord::renders),
                Codec.BOOL.optionalFieldOf("has_cosmetic", true).forGetter(CurioStackRecord::hasCosmetic)
            ).apply(inst, ::CurioStackRecord)
        }
    }
}

data class DummyItemData(
    val tier: DummyTier = DummyTier.BASE,
    val config: DummyConfig = DummyConfig(),
    val armor: List<ItemStack> = List(4) { ItemStack.EMPTY },
    val hands: List<ItemStack> = List(2) { ItemStack.EMPTY },
    val curios: List<CurioStackRecord> = emptyList(),
    val customName: String = ""
) {
    fun hasAnyEquipmentOrConfig(): Boolean {
        if (armor.any { !it.isEmpty } || hands.any { !it.isEmpty } || curios.any { !it.stack.isEmpty || !it.cosmeticStack.isEmpty || !it.renders }) return true
        if (customName.isNotBlank()) return true
        if (config.activeMode != CombatMode.SIMPLE) return true
        if (!config.floatingDamageEnabled) return true
        if (config.tankMaxHp != 20.0) return true
        if (!config.mimicryProfile.isDefaultDummy) return true
        if (config.themeProfile != null) return true
        return false
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DummyItemData) return false
        if (tier != other.tier || config != other.config || customName != other.customName) return false
        if (armor.size != other.armor.size || hands.size != other.hands.size || curios != other.curios) return false
        for (i in armor.indices) {
            if (!ItemStack.matches(armor[i], other.armor[i])) return false
        }
        for (i in hands.indices) {
            if (!ItemStack.matches(hands[i], other.hands[i])) return false
        }
        return true
    }

    override fun hashCode(): Int {
        var result = tier.hashCode()
        result = 31 * result + config.hashCode()
        armor.forEach { result = 31 * result + ItemStack.hashItemAndComponents(it) }
        hands.forEach { result = 31 * result + ItemStack.hashItemAndComponents(it) }
        result = 31 * result + curios.hashCode()
        result = 31 * result + customName.hashCode()
        return result
    }

    companion object {
        private val THEME_CODEC: Codec<org.ian.trainingdummy.core.ui.UiThemeProfile> =
            net.minecraft.nbt.CompoundTag.CODEC.xmap(
                PayloadCodecs::readThemeTag,
                PayloadCodecs::writeThemeTag
            )

        private val CONFIG_CODEC: Codec<DummyConfig> = RecordCodecBuilder.create { inst ->
            inst.group(
                Codec.STRING.optionalFieldOf("tier", DummyTier.BASE.id).forGetter { it.tier.id },
                Codec.STRING.optionalFieldOf("mode", CombatMode.SIMPLE.id).forGetter { it.activeMode.id },
                Codec.BOOL.optionalFieldOf("floating", true).forGetter(DummyConfig::floatingDamageEnabled),
                Codec.DOUBLE.optionalFieldOf("tank_hp", 20.0).forGetter(DummyConfig::tankMaxHp),
                Codec.LONG.optionalFieldOf("dps_win", 5000L).forGetter(DummyConfig::dpsWindowMs),
                Codec.LONG.optionalFieldOf("dps_idle", 5000L).forGetter(DummyConfig::dpsInactivityResetMs),
                Codec.STRING.optionalFieldOf("mimic_id", EntityMimicryProfile.DEFAULT_ID).forGetter { it.mimicryProfile.entityTypeId },
                Codec.STRING.optionalFieldOf("mimic_name", "Training Dummy").forGetter { it.mimicryProfile.displayName },
                Codec.STRING.optionalFieldOf("mimic_cat", "none").forGetter { it.mimicryProfile.creatureCategory },
                Codec.STRING.optionalFieldOf("custom_name", "").forGetter(DummyConfig::customName),
                THEME_CODEC.optionalFieldOf("theme").forGetter { java.util.Optional.ofNullable(it.themeProfile) }
            ).apply(inst) { tierId, modeId, floating, tankHp, dpsWin, dpsIdle, mimicId, mimicName, mimicCat, cName, themeOpt ->
                DummyConfig(
                    tier = DummyTier.fromId(tierId),
                    activeMode = CombatMode.fromId(modeId),
                    floatingDamageEnabled = floating,
                    tankMaxHp = tankHp,
                    dpsWindowMs = dpsWin,
                    dpsInactivityResetMs = dpsIdle,
                    mimicryProfile = EntityMimicryProfile(mimicId, mimicName, mimicCat),
                    customName = cName,
                    themeProfile = themeOpt.orElse(null)
                ).coerced()
            }
        }

        val CODEC: Codec<DummyItemData> = RecordCodecBuilder.create { inst ->
            inst.group(
                Codec.STRING.optionalFieldOf("tier", DummyTier.BASE.id).forGetter { it.tier.id },
                CONFIG_CODEC.optionalFieldOf("config", DummyConfig()).forGetter(DummyItemData::config),
                ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("armor", emptyList()).forGetter(DummyItemData::armor),
                ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("hands", emptyList()).forGetter(DummyItemData::hands),
                CurioStackRecord.CODEC.listOf().optionalFieldOf("curios", emptyList()).forGetter(DummyItemData::curios),
                Codec.STRING.optionalFieldOf("custom_name", "").forGetter(DummyItemData::customName)
            ).apply(inst) { tierId, cfg, armor, hands, curios, cName ->
                val normArmor = List(4) { idx -> armor.getOrElse(idx) { ItemStack.EMPTY } }
                val normHands = List(2) { idx -> hands.getOrElse(idx) { ItemStack.EMPTY } }
                DummyItemData(DummyTier.fromId(tierId), cfg, normArmor, normHands, curios, cName)
            }
        }

        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, DummyItemData> = StreamCodec.of(
            { buf, data ->
                buf.writeUtf(data.tier.id, 32)
                PayloadCodecs.writeDummyConfig(buf, data.config)
                for (i in 0 until 4) {
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, data.armor.getOrElse(i) { ItemStack.EMPTY })
                }
                for (i in 0 until 2) {
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, data.hands.getOrElse(i) { ItemStack.EMPTY })
                }
                buf.writeVarInt(data.curios.size)
                for (c in data.curios) {
                    buf.writeUtf(c.slotType, 64)
                    buf.writeVarInt(c.slotIndex)
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, c.stack)
                    ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, c.cosmeticStack)
                    buf.writeBoolean(c.renders)
                    buf.writeBoolean(c.hasCosmetic)
                }
                buf.writeUtf(data.customName, 128)
            },
            { buf ->
                val tier = DummyTier.fromId(buf.readUtf(32))
                val cfg = PayloadCodecs.readDummyConfig(buf)
                val armor = List(4) { ItemStack.OPTIONAL_STREAM_CODEC.decode(buf) }
                val hands = List(2) { ItemStack.OPTIONAL_STREAM_CODEC.decode(buf) }
                val curioCount = buf.readVarInt().coerceIn(0, 256)
                val curios = ArrayList<CurioStackRecord>(curioCount)
                repeat(curioCount) {
                    val slotType = buf.readUtf(64)
                    val slotIndex = buf.readVarInt()
                    val stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
                    val cosmeticStack = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf)
                    val renders = buf.readBoolean()
                    val hasCosmetic = buf.readBoolean()
                    curios.add(CurioStackRecord(slotType, slotIndex, stack, cosmeticStack, renders, hasCosmetic))
                }
                val customName = buf.readUtf(128)
                DummyItemData(tier, cfg, armor, hands, curios, customName)
            }
        )
    }
}
