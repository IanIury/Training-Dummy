package org.ian.trainingdummy.platform.compat

import com.google.common.collect.ImmutableMultimap
import com.google.common.collect.Multimap
import net.minecraft.core.Holder
import net.minecraft.core.NonNullList
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.ItemTags
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.ai.attributes.Attribute
import net.minecraft.world.entity.ai.attributes.AttributeModifier
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.neoforged.bus.api.Event
import net.neoforged.fml.ModList
import net.neoforged.neoforge.capabilities.EntityCapability
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent
import net.neoforged.neoforge.common.NeoForge
import org.ian.trainingdummy.platform.TrainingDummyMod
import org.ian.trainingdummy.platform.entity.TrainingDummyEntity
import org.ian.trainingdummy.platform.registry.ModEntities
import java.lang.reflect.Constructor
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.LinkedHashMap
import java.util.Optional
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Predicate

/**
 * Reflection-based optional integration for Curios (and Artifacts / any Curios-backed mod)
 * on NeoForge 1.21.1 without requiring Curios at compile time or crashing if absent.
 *
 * Provides:
 * - Full AttributeModifier synchronization (including custom mod-owned modifier IDs like Artifacts)
 * - Functional curioTick, onEquip, and onUnequip execution inside safe try/catch guards
 * - Cosmetic slot & per-slot visibility metadata (cosmetic slots NEVER apply attributes or ticks)
 * - Dynamic ICuriosItemHandler capability registration for TrainingDummyEntity so
 *   CuriosApi.getCuriosInventory(dummy) works natively for Artifacts and other Curios mods.
 */
object CuriosCompat {

    data class CurioSlotEntry(
        val slotType: String,
        val slotIndex: Int,
        val stack: ItemStack,
        val cosmeticStack: ItemStack = ItemStack.EMPTY,
        val renders: Boolean = true,
        val hasCosmetic: Boolean = true
    )

    private var initialized = false
    private var loaded = false

    private var curiosApiClass: Class<*>? = null
    private var slotContextClass: Class<*>? = null
    private var slotContextCtor: Constructor<*>? = null
    private var slotResultClass: Class<*>? = null
    private var slotResultCtor: Constructor<*>? = null
    private var curioChangeEventCtor: Constructor<*>? = null
    private var iCuriosItemHandlerClass: Class<*>? = null
    private var iCurioStacksHandlerClass: Class<*>? = null
    private var iDynamicStackHandlerClass: Class<*>? = null
    private var iCurioClass: Class<*>? = null
    private var iCurioItemClass: Class<*>? = null

    private var mGetCuriosInventory: Method? = null
    private var mGetCurio: Method? = null
    private var mGetAttributeModifiers: Method? = null
    private var mIsStackValid: Method? = null

    private var mHandlerGetCurios: Method? = null
    private var mStacksHandlerGetStacks: Method? = null
    private var mStacksHandlerGetCosmeticStacks: Method? = null
    private var mStacksHandlerGetRenders: Method? = null
    private var mStacksHandlerHasCosmetic: Method? = null
    private var mDynGetSlots: Method? = null
    private var mDynGetStackInSlot: Method? = null
    private var mDynSetStackInSlot: Method? = null

    private var mICurioTick: Method? = null
    private var mICurioOnEquip: Method? = null
    private var mICurioOnUnequip: Method? = null
    private var mICurioGetAttrModifiers: Method? = null

    private var mICurioItemTick: Method? = null
    private var mICurioItemOnEquip: Method? = null
    private var mICurioItemOnUnequip: Method? = null
    private var mICurioItemGetAttrModifiers: Method? = null

    private var mApiGetSlotBool: Method? = null
    private var mApiGetSlotsBool: Method? = null
    private var mApiGetSlotsNoArg: Method? = null
    private var mSlotTypeGetIcon: Method? = null
    private var mSlotTypeHasCosmetic: Method? = null

    private val slotIconCache = ConcurrentHashMap<String, Optional<ResourceLocation>>()
    private val slotHasCosmeticCache = ConcurrentHashMap<String, Boolean>()
    private val loggedHookFailures = ConcurrentHashMap.newKeySet<String>()

    /**
     * Tracks exact (AttributeHolder, ModifierId) pairs applied to each Dummy so that
     * modifiers with custom mod-owned ResourceLocation IDs (e.g., Artifacts) are always
     * cleanly removed on swap/unequip.
     */
    private val appliedModifiersByDummy: MutableMap<TrainingDummyEntity, MutableList<Pair<Holder<Attribute>, ResourceLocation>>> =
        Collections.synchronizedMap(WeakHashMap())

    private val proxyHandlerCache: MutableMap<TrainingDummyEntity, Any> =
        Collections.synchronizedMap(WeakHashMap())

    private var capabilityRegistered = false

    fun isLoaded(): Boolean {
        if (!initialized) {
            initialized = true
            loaded = ModList.get().isLoaded("curios")
            if (loaded) {
                initReflection()
            }
        }
        return loaded
    }

    fun isCapabilityRegistered(): Boolean = capabilityRegistered

    fun isArtifactsLoaded(): Boolean = ModList.get().isLoaded("artifacts")

    private fun initReflection() {
        try {
            val apiCls = Class.forName("top.theillusivec4.curios.api.CuriosApi")
            val ctxCls = Class.forName("top.theillusivec4.curios.api.SlotContext")
            val handlerCls = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler")
            val stacksHandlerCls = Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler")
            val dynHandlerCls = Class.forName("top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler")
            val iCurioCls = Class.forName("top.theillusivec4.curios.api.type.capability.ICurio")
            val iCurioItemCls = runCatching {
                Class.forName("top.theillusivec4.curios.api.type.capability.ICurioItem")
            }.getOrNull()
            val srCls = runCatching {
                Class.forName("top.theillusivec4.curios.api.SlotResult")
            }.getOrNull()

            curiosApiClass = apiCls
            slotContextClass = ctxCls
            slotResultClass = srCls
            iCuriosItemHandlerClass = handlerCls
            iCurioStacksHandlerClass = stacksHandlerCls
            iDynamicStackHandlerClass = dynHandlerCls
            iCurioClass = iCurioCls
            iCurioItemClass = iCurioItemCls

            slotContextCtor = ctxCls.getConstructor(
                String::class.java,
                LivingEntity::class.java,
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType
            )
            slotResultCtor = srCls?.let {
                runCatching { it.getConstructor(ctxCls, ItemStack::class.java) }.getOrNull()
            }
            curioChangeEventCtor = runCatching {
                val evCls = Class.forName("top.theillusivec4.curios.api.event.CurioChangeEvent")
                evCls.getConstructor(
                    LivingEntity::class.java,
                    String::class.java,
                    Int::class.javaPrimitiveType,
                    ItemStack::class.java,
                    ItemStack::class.java
                )
            }.getOrNull()

            mGetCuriosInventory = apiCls.getMethod("getCuriosInventory", LivingEntity::class.java)
            mGetCurio = apiCls.getMethod("getCurio", ItemStack::class.java)
            mGetAttributeModifiers = apiCls.getMethod(
                "getAttributeModifiers",
                ctxCls,
                ResourceLocation::class.java,
                ItemStack::class.java
            )
            mIsStackValid = runCatching {
                apiCls.getMethod("isStackValid", ctxCls, ItemStack::class.java)
            }.getOrNull()

            mHandlerGetCurios = handlerCls.getMethod("getCurios")
            mStacksHandlerGetStacks = stacksHandlerCls.getMethod("getStacks")
            mStacksHandlerGetCosmeticStacks = runCatching { stacksHandlerCls.getMethod("getCosmeticStacks") }.getOrNull()
            mStacksHandlerGetRenders = runCatching { stacksHandlerCls.getMethod("getRenders") }.getOrNull()
            mStacksHandlerHasCosmetic = runCatching { stacksHandlerCls.getMethod("hasCosmetic") }.getOrNull()
            mDynGetSlots = dynHandlerCls.getMethod("getSlots")
            mDynGetStackInSlot = dynHandlerCls.getMethod("getStackInSlot", Int::class.javaPrimitiveType)
            mDynSetStackInSlot = dynHandlerCls.getMethod("setStackInSlot", Int::class.javaPrimitiveType, ItemStack::class.java)

            mICurioTick = runCatching { iCurioCls.getMethod("curioTick", ctxCls) }.getOrNull()
            mICurioOnEquip = runCatching { iCurioCls.getMethod("onEquip", ctxCls, ItemStack::class.java) }.getOrNull()
            mICurioOnUnequip = runCatching { iCurioCls.getMethod("onUnequip", ctxCls, ItemStack::class.java) }.getOrNull()
            mICurioGetAttrModifiers = runCatching {
                iCurioCls.getMethod("getAttributeModifiers", ctxCls, ResourceLocation::class.java)
            }.getOrNull()

            if (iCurioItemCls != null) {
                mICurioItemTick = runCatching {
                    iCurioItemCls.getMethod("curioTick", ctxCls, ItemStack::class.java)
                }.getOrNull()
                mICurioItemOnEquip = runCatching {
                    iCurioItemCls.getMethod("onEquip", ctxCls, ItemStack::class.java, ItemStack::class.java)
                }.getOrNull()
                mICurioItemOnUnequip = runCatching {
                    iCurioItemCls.getMethod("onUnequip", ctxCls, ItemStack::class.java, ItemStack::class.java)
                }.getOrNull()
                mICurioItemGetAttrModifiers = runCatching {
                    iCurioItemCls.getMethod("getAttributeModifiers", ctxCls, ResourceLocation::class.java, ItemStack::class.java)
                }.getOrNull()
            }

            val iSlotTypeCls = runCatching { Class.forName("top.theillusivec4.curios.api.type.ISlotType") }.getOrNull()
            mSlotTypeGetIcon = iSlotTypeCls?.let { runCatching { it.getMethod("getIcon") }.getOrNull() }
            mSlotTypeHasCosmetic = iSlotTypeCls?.let { runCatching { it.getMethod("hasCosmetic") }.getOrNull() }
            mApiGetSlotBool = runCatching { apiCls.getMethod("getSlot", String::class.java, Boolean::class.javaPrimitiveType) }.getOrNull()
            mApiGetSlotsBool = runCatching { apiCls.getMethod("getSlots", Boolean::class.javaPrimitiveType) }.getOrNull()
            mApiGetSlotsNoArg = runCatching { apiCls.getMethod("getSlots") }.getOrNull()
        } catch (ex: Throwable) {
            TrainingDummyMod.LOGGER.warn("Curios detected but failed to bind reflection hooks cleanly", ex)
            loaded = false
        }
    }

    /**
     * Registers a CuriosCapability.INVENTORY EntityCapability provider for TrainingDummyEntity
     * so CuriosApi.getCuriosInventory(dummy) works natively for Artifacts and other Curios mods.
     */
    @Suppress("UNCHECKED_CAST")
    fun registerDummyCapability(event: RegisterCapabilitiesEvent) {
        if (!isLoaded()) return
        try {
            val capCls = Class.forName("top.theillusivec4.curios.api.CuriosCapability")
            val invField = capCls.getField("INVENTORY")
            val invCap = invField.get(null) as? EntityCapability<Any, Void?> ?: return
            if (iCuriosItemHandlerClass == null || iCurioStacksHandlerClass == null || iDynamicStackHandlerClass == null) return

            event.registerEntity(invCap, ModEntities.TRAINING_DUMMY) { dummy, _ ->
                getOrCreateDummyHandlerProxy(dummy)
            }
            capabilityRegistered = true
            TrainingDummyMod.LOGGER.info("Registered Curios INVENTORY capability provider for TrainingDummyEntity.")
        } catch (ex: Throwable) {
            TrainingDummyMod.LOGGER.warn("Could not register Curios INVENTORY capability for TrainingDummyEntity: {}", ex.message)
        }
    }

    private fun getOrCreateDummyHandlerProxy(dummy: TrainingDummyEntity): Any? {
        val handlerCls = iCuriosItemHandlerClass ?: return null
        return proxyHandlerCache.computeIfAbsent(dummy) { entity ->
            Proxy.newProxyInstance(
                handlerCls.classLoader,
                arrayOf(handlerCls),
                DummyCuriosItemHandlerInvocation(entity)
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun getEntityCurioSlots(entity: LivingEntity): List<CurioSlotEntry> {
        if (!isLoaded()) return emptyList()
        if (entity is TrainingDummyEntity) {
            return entity.getCurioSlots()
        }
        return try {
            val optHandler = mGetCuriosInventory?.invoke(null, entity) as? Optional<*> ?: return emptyList()
            if (optHandler.isEmpty) return emptyList()
            val handler = optHandler.get()
            val map = mHandlerGetCurios?.invoke(handler) as? Map<String, Any> ?: return emptyList()
            val out = mutableListOf<CurioSlotEntry>()
            for ((slotType, stacksHandler) in map) {
                val dyn = mStacksHandlerGetStacks?.invoke(stacksHandler) ?: continue
                val cosDyn = runCatching { mStacksHandlerGetCosmeticStacks?.invoke(stacksHandler) }.getOrNull()
                val rendersList = runCatching { mStacksHandlerGetRenders?.invoke(stacksHandler) as? List<*> }.getOrNull()
                val hasCosmetic = runCatching {
                    mStacksHandlerHasCosmetic?.invoke(stacksHandler) as? Boolean
                }.getOrNull() ?: querySlotHasCosmetic(slotType)
                val count = (mDynGetSlots?.invoke(dyn) as? Int) ?: 0
                for (i in 0 until count) {
                    val stack = (mDynGetStackInSlot?.invoke(dyn, i) as? ItemStack) ?: ItemStack.EMPTY
                    val cosStack = if (cosDyn != null) {
                        runCatching { mDynGetStackInSlot?.invoke(cosDyn, i) as? ItemStack }.getOrNull() ?: ItemStack.EMPTY
                    } else {
                        ItemStack.EMPTY
                    }
                    val renders = (rendersList?.getOrNull(i) as? Boolean) ?: true
                    out.add(
                        CurioSlotEntry(
                            slotType = slotType,
                            slotIndex = i,
                            stack = stack.copy(),
                            cosmeticStack = cosStack.copy(),
                            renders = renders,
                            hasCosmetic = hasCosmetic
                        )
                    )
                }
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun setEntityCurioSlot(entity: LivingEntity, slotType: String, slotIndex: Int, stack: ItemStack): Boolean {
        if (!isLoaded()) return false
        if (entity is TrainingDummyEntity) {
            entity.setCurioStack(slotType, slotIndex, stack)
            return true
        }
        return try {
            val optHandler = mGetCuriosInventory?.invoke(null, entity) as? Optional<*> ?: return false
            if (optHandler.isEmpty) return false
            val handler = optHandler.get()
            val map = mHandlerGetCurios?.invoke(handler) as? Map<String, Any> ?: return false
            val stacksHandler = map[slotType] ?: return false
            val dyn = mStacksHandlerGetStacks?.invoke(stacksHandler) ?: return false
            val count = (mDynGetSlots?.invoke(dyn) as? Int) ?: 0
            if (slotIndex !in 0 until count) return false

            val prev = (mDynGetStackInSlot?.invoke(dyn, slotIndex) as? ItemStack)?.copy() ?: ItemStack.EMPTY
            mDynSetStackInSlot?.invoke(dyn, slotIndex, stack.copy())

            val ctx = createSlotContext(slotType, entity, slotIndex, cosmetic = false, visible = true)
            if (ctx != null) {
                if (!prev.isEmpty) {
                    invokeOnUnequip(ctx, prev, stack)
                }
                if (!stack.isEmpty) {
                    invokeOnEquip(ctx, stack, prev)
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun canEquipInCurioSlot(entity: LivingEntity, slotType: String, slotIndex: Int, stack: ItemStack): Boolean {
        if (stack.isEmpty) return true
        if (!isLoaded()) return false
        val ctx = createSlotContext(slotType, entity, slotIndex, cosmetic = false, visible = true)
        if (ctx != null && mIsStackValid != null) {
            val valid = runCatching { mIsStackValid?.invoke(null, ctx, stack) as? Boolean }.getOrNull()
            if (valid != null) return valid
        }
        val slotTag = ItemTags.create(ResourceLocation.fromNamespaceAndPath("curios", slotType))
        val genericTag = ItemTags.create(ResourceLocation.fromNamespaceAndPath("curios", "curio"))
        return stack.`is`(slotTag) || stack.`is`(genericTag) || getICurio(stack) != null || isICurioItem(stack)
    }

    fun isCurioItem(stack: ItemStack): Boolean {
        if (stack.isEmpty || !isLoaded()) return false
        if (getICurio(stack) != null || isICurioItem(stack)) return true
        return stack.tags.anyMatch { it.location().namespace == "curios" }
    }

    fun findTargetCurioSlot(
        referenceEntity: LivingEntity,
        currentSlots: List<CurioSlotEntry>,
        stack: ItemStack
    ): CurioSlotEntry? {
        if (stack.isEmpty || !isLoaded()) return null
        val candidates = currentSlots.filter { canEquipInCurioSlot(referenceEntity, it.slotType, it.slotIndex, stack) }
        return candidates.firstOrNull { it.stack.isEmpty } ?: candidates.firstOrNull()
    }

    /**
     * Synchronizes all functional Curios/Artifacts AttributeModifiers directly onto the Dummy's AttributeMap.
     * Cosmetic slots are strictly excluded.
     */
    @Suppress("UNCHECKED_CAST")
    fun applyCurioAttributesToDummy(dummy: TrainingDummyEntity, slots: List<CurioSlotEntry>) {
        // 1. Remove every modifier previously applied by CuriosCompat (even custom mod-owned IDs like Artifacts)
        val previous = appliedModifiersByDummy.remove(dummy)
        if (previous != null) {
            for ((attrHolder, modId) in previous) {
                dummy.getAttribute(attrHolder)?.removeModifier(modId)
            }
        }
        // Fallback sweep for any legacy trainingdummy:curio/* transient modifiers
        for (holder in BuiltInRegistries.ATTRIBUTE.holders()) {
            val inst = dummy.getAttribute(holder) ?: continue
            val staleIds = inst.modifiers
                .filter { it.id().namespace == TrainingDummyMod.ID && it.id().path.startsWith("curio/") }
                .map { it.id() }
            staleIds.forEach { inst.removeModifier(it) }
        }

        if (!isLoaded()) {
            if (dummy.health > dummy.maxHealth) dummy.health = dummy.maxHealth
            return
        }

        val newlyApplied = mutableListOf<Pair<Holder<Attribute>, ResourceLocation>>()

        // 2. Apply modifiers ONLY from functional slots (never cosmeticStack)
        for (slot in slots) {
            val stack = slot.stack
            if (stack.isEmpty) continue
            val ctx = createSlotContext(slot.slotType, dummy, slot.slotIndex, cosmetic = false, visible = slot.renders) ?: continue
            val modId = ResourceLocation.fromNamespaceAndPath(
                TrainingDummyMod.ID,
                "curio/${slot.slotType}_${slot.slotIndex}"
            )

            val collected = LinkedHashMap<Pair<Holder<Attribute>, ResourceLocation>, AttributeModifier>()

            val apiMap = runCatching {
                mGetAttributeModifiers?.invoke(null, ctx, modId, stack) as? Multimap<Holder<Attribute>, AttributeModifier>
            }.getOrNull()
            apiMap?.forEach { attrHolder, modifier ->
                collected[attrHolder to modifier.id()] = modifier
            }

            // Secondary merge via ICurio / ICurioItem directly so dynamic modifiers are never skipped
            val ic = getICurio(stack)
            val icMap = if (ic != null && mICurioGetAttrModifiers != null) {
                runCatching {
                    mICurioGetAttrModifiers?.invoke(ic, ctx, modId) as? Multimap<Holder<Attribute>, AttributeModifier>
                }.getOrNull()
            } else if (isICurioItem(stack) && mICurioItemGetAttrModifiers != null) {
                runCatching {
                    mICurioItemGetAttrModifiers?.invoke(stack.item, ctx, modId, stack) as? Multimap<Holder<Attribute>, AttributeModifier>
                }.getOrNull()
            } else {
                null
            }
            icMap?.forEach { attrHolder, modifier ->
                collected.putIfAbsent(attrHolder to modifier.id(), modifier)
            }

            for ((key, modifier) in collected) {
                val (attrHolder, modifierId) = key
                val attrInst = dummy.getAttribute(attrHolder)
                if (attrInst != null) {
                    attrInst.removeModifier(modifierId)
                    attrInst.addTransientModifier(modifier)
                    newlyApplied.add(attrHolder to modifierId)
                }
            }
        }

        if (newlyApplied.isNotEmpty()) {
            appliedModifiersByDummy[dummy] = newlyApplied
        }
        if (dummy.health > dummy.maxHealth) {
            dummy.health = dummy.maxHealth
        }
    }

    /**
     * Fires onUnequip / onEquip lifecycle callbacks AND posts CurioChangeEvent on NeoForge.EVENT_BUS
     * whenever a functional Curio slot changes on the Dummy.
     * NEVER call for cosmetic slots.
     *
     * Compatibility notes for third-party Curios mods on LivingEntity (non-Player):
     * - Works natively on TrainingDummyEntity:
     *   * Static & dynamic AttributeModifiers (e.g., Iron's Spellbooks Spell Books, Apothic/modded Curios)
     *   * Reactive LivingEntity damage/inventory hooks using CuriosApi.getCuriosInventory(entity) (e.g., Obsidian Skull)
     *   * ICurio.curioTick / onEquip / onUnequip and CurioChangeEvent listeners targeting LivingEntity
     * - Third-party mod limitations (guarded safely without crashing):
     *   * Items whose mod event handlers explicitly check `entity instanceof Player` / `ServerPlayer`
     *     (e.g., Player-gated fire immunity on Iron's Spellbooks' Fireward Ring, or Player-only ability
     *     handlers in Artifacts such as Scarf of Invisibility / Charm of Shrinking if gated to Player)
     *     cannot bypass the upstream mod's `instanceof Player` check; any ClassCastException is logged once at DEBUG.
     */
    fun fireCurioEquipChange(
        dummy: TrainingDummyEntity,
        slotType: String,
        slotIndex: Int,
        oldStack: ItemStack,
        newStack: ItemStack,
        visible: Boolean = true
    ) {
        if (!isLoaded() || dummy.level().isClientSide) return
        if (ItemStack.matches(oldStack, newStack)) return
        val ctx = createSlotContext(slotType, dummy, slotIndex, cosmetic = false, visible = visible) ?: return
        if (!oldStack.isEmpty) {
            invokeOnUnequip(ctx, oldStack, newStack)
        }
        if (!newStack.isEmpty) {
            invokeOnEquip(ctx, newStack, oldStack)
        }
        postCurioChangeEvent(dummy, slotType, slotIndex, oldStack, newStack)
    }

    private fun postCurioChangeEvent(
        dummy: TrainingDummyEntity,
        slotType: String,
        slotIndex: Int,
        oldStack: ItemStack,
        newStack: ItemStack
    ) {
        val ctor = curioChangeEventCtor ?: return
        try {
            val event = ctor.newInstance(dummy, slotType, slotIndex, oldStack.copy(), newStack.copy()) as? Event ?: return
            NeoForge.EVENT_BUS.post(event)
        } catch (ex: Throwable) {
            val cause = ex.cause ?: ex
            val note = if (cause is ClassCastException) " (upstream mod listener requires Player)" else ""
            logHookFailureOnce("curioChangeEvent:$slotType:${newStack.item.descriptionId}$note", cause)
        }
    }

    /**
     * Executes ICurio.curioTick / ICurioItem.curioTick for all functional Curios equipped on the Dummy.
     * Cosmetic slots are strictly ignored. All invocations run inside try/catch for Player-only mod safety.
     */
    fun tickDummyCurios(dummy: TrainingDummyEntity, slots: List<CurioSlotEntry>) {
        if (!isLoaded() || dummy.level().isClientSide) return
        for (slot in slots) {
            val stack = slot.stack
            if (stack.isEmpty) continue
            val ctx = createSlotContext(slot.slotType, dummy, slot.slotIndex, cosmetic = false, visible = slot.renders) ?: continue
            val ic = getICurio(stack)
            if (ic != null && mICurioTick != null) {
                try {
                    mICurioTick?.invoke(ic, ctx)
                } catch (ex: Throwable) {
                    logHookFailureOnce("tick:${stack.item.descriptionId}", ex)
                }
            } else if (isICurioItem(stack) && mICurioItemTick != null) {
                try {
                    mICurioItemTick?.invoke(stack.item, ctx, stack)
                } catch (ex: Throwable) {
                    logHookFailureOnce("itemTick:${stack.item.descriptionId}", ex)
                }
            }
        }
    }

    /**
     * Resolves whether a given Curio slot type supports cosmetic slots via ISlotType.hasCosmetic().
     */
    fun querySlotHasCosmetic(slotType: String): Boolean {
        if (!isLoaded() || slotType.isBlank()) return true
        return slotHasCosmeticCache.computeIfAbsent(slotType) { key ->
            runCatching {
                val obj = resolveSlotTypeObject(key)
                if (obj != null && mSlotTypeHasCosmetic != null) {
                    (mSlotTypeHasCosmetic?.invoke(obj) as? Boolean) ?: true
                } else {
                    true
                }
            }.getOrDefault(true)
        }
    }

    /**
     * Resolves the official Curios slot icon ResourceLocation via ISlotType.getIcon() (cached per slotType).
     */
    fun getSlotIcon(slotType: String): ResourceLocation? {
        if (!isLoaded() || slotType.isBlank()) return null
        return slotIconCache.computeIfAbsent(slotType) { key ->
            val icon = runCatching {
                val slotTypeObj = resolveSlotTypeObject(key)
                val fromApi = if (slotTypeObj != null && mSlotTypeGetIcon != null) {
                    mSlotTypeGetIcon?.invoke(slotTypeObj) as? ResourceLocation
                } else {
                    null
                }
                fromApi ?: ResourceLocation.fromNamespaceAndPath("curios", "slot/empty_${key}_slot")
            }.getOrNull()
            Optional.ofNullable(icon)
        }.orElse(null)
    }

    private fun resolveSlotTypeObject(slotType: String): Any? {
        var slotTypeObj: Any? = null
        if (mApiGetSlotBool != null) {
            val opt = runCatching { mApiGetSlotBool?.invoke(null, slotType, true) as? Optional<*> }.getOrNull()
            if (opt != null && opt.isPresent) slotTypeObj = opt.get()
        }
        if (slotTypeObj == null && mApiGetSlotsBool != null) {
            val map = runCatching { mApiGetSlotsBool?.invoke(null, true) as? Map<*, *> }.getOrNull()
            slotTypeObj = map?.get(slotType)
        }
        if (slotTypeObj == null && mApiGetSlotsNoArg != null) {
            val map = runCatching { mApiGetSlotsNoArg?.invoke(null) as? Map<*, *> }.getOrNull()
            slotTypeObj = map?.get(slotType)
        }
        return slotTypeObj
    }

    private fun invokeOnEquip(ctx: Any, newStack: ItemStack, prevStack: ItemStack) {
        val ic = getICurio(newStack)
        if (ic != null && mICurioOnEquip != null) {
            try {
                mICurioOnEquip?.invoke(ic, ctx, prevStack)
            } catch (ex: Throwable) {
                logHookFailureOnce("onEquip:${newStack.item.descriptionId}", ex)
            }
        } else if (isICurioItem(newStack) && mICurioItemOnEquip != null) {
            try {
                mICurioItemOnEquip?.invoke(newStack.item, ctx, prevStack, newStack)
            } catch (ex: Throwable) {
                logHookFailureOnce("itemOnEquip:${newStack.item.descriptionId}", ex)
            }
        }
    }

    private fun invokeOnUnequip(ctx: Any, oldStack: ItemStack, newStack: ItemStack) {
        val ic = getICurio(oldStack)
        if (ic != null && mICurioOnUnequip != null) {
            try {
                mICurioOnUnequip?.invoke(ic, ctx, newStack)
            } catch (ex: Throwable) {
                logHookFailureOnce("onUnequip:${oldStack.item.descriptionId}", ex)
            }
        } else if (isICurioItem(oldStack) && mICurioItemOnUnequip != null) {
            try {
                mICurioItemOnUnequip?.invoke(oldStack.item, ctx, newStack, oldStack)
            } catch (ex: Throwable) {
                logHookFailureOnce("itemOnUnequip:${oldStack.item.descriptionId}", ex)
            }
        }
    }

    private fun logHookFailureOnce(key: String, ex: Throwable) {
        if (loggedHookFailures.add(key)) {
            val root = ex.cause ?: ex
            if (root is ClassCastException) {
                TrainingDummyMod.LOGGER.debug(
                    "Curio callback {} requires Player (not generic LivingEntity); skipped safely on TrainingDummyEntity: {}",
                    key,
                    root.message
                )
            } else {
                TrainingDummyMod.LOGGER.debug(
                    "Curio callback {} skipped safely on TrainingDummyEntity: {}",
                    key,
                    root.message
                )
            }
        }
    }

    private fun createSlotContext(
        slotType: String,
        entity: LivingEntity,
        slotIndex: Int,
        cosmetic: Boolean = false,
        visible: Boolean = true
    ): Any? = runCatching {
        slotContextCtor?.newInstance(slotType, entity, slotIndex, cosmetic, visible)
    }.getOrNull()

    private fun createSlotResult(entry: CurioSlotEntry, entity: LivingEntity): Any? {
        val ctx = createSlotContext(entry.slotType, entity, entry.slotIndex, cosmetic = false, visible = entry.renders) ?: return null
        return runCatching { slotResultCtor?.newInstance(ctx, entry.stack) }.getOrNull()
    }

    private fun getICurio(stack: ItemStack): Any? {
        if (stack.isEmpty || mGetCurio == null) return null
        val opt = runCatching { mGetCurio?.invoke(null, stack) as? Optional<*> }.getOrNull() ?: return null
        return if (opt.isPresent) opt.get() else null
    }

    private fun isICurioItem(stack: ItemStack): Boolean {
        val cls = iCurioItemClass ?: return false
        return !stack.isEmpty && cls.isInstance(stack.item)
    }

    /**
     * Dynamic Proxy implementing top.theillusivec4.curios.api.type.capability.ICuriosItemHandler
     * backed directly by TrainingDummyEntity's functional and cosmetic Curio slots.
     */
    private class DummyCuriosItemHandlerInvocation(
        private val dummy: TrainingDummyEntity
    ) : InvocationHandler {

        @Suppress("UNCHECKED_CAST")
        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            return try {
                invokeInternal(proxy, method, args)
            } catch (ex: Throwable) {
                logHookFailureOnce("handlerProxy:${method.name}", ex)
                defaultReturnValue(method.returnType)
            }
        }

        @Suppress("UNCHECKED_CAST")
        private fun invokeInternal(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            return when (method.name) {
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "DummyCuriosItemHandler(${dummy.id})"
                "getWearer" -> dummy
                "getCurios" -> buildStacksHandlerMap()
                "getStacksHandler" -> {
                    val id = args?.getOrNull(0) as? String
                    Optional.ofNullable(id?.let { buildStacksHandlerMap()[it] })
                }
                "getSlots" -> dummy.getCurioSlots().size
                "getVisibleSlots" -> dummy.getCurioSlots().count { it.renders }
                "getEquippedCurios" -> createDynamicHandlerProxy(
                    slotType = "equipped",
                    isCosmetic = false,
                    allFlattened = true
                )
                "isEquipped" -> {
                    val arg = args?.getOrNull(0)
                    when (arg) {
                        is Item -> dummy.getCurioSlots().any { !it.stack.isEmpty && it.stack.`is`(arg) }
                        is Predicate<*> -> {
                            val pred = arg as Predicate<ItemStack>
                            dummy.getCurioSlots().any { !it.stack.isEmpty && runCatching { pred.test(it.stack) }.getOrDefault(false) }
                        }
                        else -> false
                    }
                }
                "findFirstCurio" -> {
                    val arg = args?.getOrNull(0)
                    val matched = when (arg) {
                        is Item -> dummy.getCurioSlots().firstOrNull { !it.stack.isEmpty && it.stack.`is`(arg) }
                        is Predicate<*> -> {
                            val pred = arg as Predicate<ItemStack>
                            dummy.getCurioSlots().firstOrNull { !it.stack.isEmpty && runCatching { pred.test(it.stack) }.getOrDefault(false) }
                        }
                        else -> null
                    }
                    Optional.ofNullable(matched?.let { createSlotResult(it, dummy) })
                }
                "findCurios" -> {
                    val arg0 = args?.getOrNull(0)
                    when {
                        args == null || args.isEmpty() -> dummy.getCurioSlots()
                            .filter { !it.stack.isEmpty }
                            .mapNotNull { createSlotResult(it, dummy) }
                        arg0 is Item -> dummy.getCurioSlots()
                            .filter { !it.stack.isEmpty && it.stack.`is`(arg0) }
                            .mapNotNull { createSlotResult(it, dummy) }
                        arg0 is Predicate<*> -> {
                            val pred = arg0 as Predicate<ItemStack>
                            val filterIds = (args.getOrNull(1) as? Array<*>)
                                ?.filterIsInstance<String>()
                                ?.toSet()
                                ?.takeIf { it.isNotEmpty() }
                            dummy.getCurioSlots()
                                .filter { entry ->
                                    !entry.stack.isEmpty &&
                                        (filterIds == null || entry.slotType in filterIds) &&
                                        runCatching { pred.test(entry.stack) }.getOrDefault(false)
                                }
                                .mapNotNull { createSlotResult(it, dummy) }
                        }
                        arg0 is Array<*> -> {
                            val ids = arg0.filterIsInstance<String>().toSet()
                            dummy.getCurioSlots()
                                .filter { !it.stack.isEmpty && (ids.isEmpty() || it.slotType in ids) }
                                .mapNotNull { createSlotResult(it, dummy) }
                        }
                        arg0 is String && args.size == 1 -> dummy.getCurioSlots()
                            .filter { !it.stack.isEmpty && it.slotType == arg0 }
                            .mapNotNull { createSlotResult(it, dummy) }
                        else -> emptyList<Any>()
                    }
                }
                "findCurio" -> {
                    val slotId = args?.getOrNull(0) as? String
                    val idx = args?.getOrNull(1) as? Int
                    val entry = if (slotId != null && idx != null) {
                        dummy.getCurioSlots().firstOrNull { it.slotType == slotId && it.slotIndex == idx && !it.stack.isEmpty }
                    } else null
                    Optional.ofNullable(entry?.let { createSlotResult(it, dummy) })
                }
                else -> defaultReturnValue(method.returnType)
            }
        }

        private fun buildStacksHandlerMap(): Map<String, Any> {
            val stacksCls = iCurioStacksHandlerClass ?: return emptyMap()
            val grouped = dummy.getCurioSlots().groupBy { it.slotType }
            val result = LinkedHashMap<String, Any>(grouped.size)
            for ((slotType, _) in grouped) {
                val proxy = Proxy.newProxyInstance(
                    stacksCls.classLoader,
                    arrayOf(stacksCls),
                    DummyStacksHandlerInvocation(dummy, slotType)
                )
                result[slotType] = proxy
            }
            return result
        }

        private fun createDynamicHandlerProxy(
            slotType: String,
            isCosmetic: Boolean,
            allFlattened: Boolean = false
        ): Any? {
            val dynCls = iDynamicStackHandlerClass ?: return null
            return Proxy.newProxyInstance(
                dynCls.classLoader,
                arrayOf(dynCls),
                DummyDynamicStackHandlerInvocation(dummy, slotType, isCosmetic, allFlattened)
            )
        }
    }

    private class DummyStacksHandlerInvocation(
        private val dummy: TrainingDummyEntity,
        private val slotType: String
    ) : InvocationHandler {
        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            return try {
                invokeInternal(proxy, method, args)
            } catch (ex: Throwable) {
                logHookFailureOnce("stacksHandlerProxy:${method.name}", ex)
                defaultReturnValue(method.returnType)
            }
        }

        private fun invokeInternal(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            val entries = dummy.getCurioSlots().filter { it.slotType == slotType }.sortedBy { it.slotIndex }
            return when (method.name) {
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "DummyCurioStacksHandler($slotType)"
                "getIdentifier" -> slotType
                "getSlots" -> entries.size
                "isVisible" -> true
                "canToggleRendering" -> true
                "hasCosmetic" -> entries.firstOrNull()?.hasCosmetic ?: querySlotHasCosmetic(slotType)
                "getSizeShift" -> 0
                "getRenders" -> {
                    val list = NonNullList.withSize(entries.size, true)
                    entries.forEachIndexed { idx, e -> list[idx] = e.renders }
                    list
                }
                "getActiveStates" -> NonNullList.withSize(entries.size, true)
                "getStacks" -> {
                    val dynCls = iDynamicStackHandlerClass ?: return null
                    Proxy.newProxyInstance(
                        dynCls.classLoader,
                        arrayOf(dynCls),
                        DummyDynamicStackHandlerInvocation(dummy, slotType, isCosmetic = false, allFlattened = false)
                    )
                }
                "getCosmeticStacks" -> {
                    val dynCls = iDynamicStackHandlerClass ?: return null
                    Proxy.newProxyInstance(
                        dynCls.classLoader,
                        arrayOf(dynCls),
                        DummyDynamicStackHandlerInvocation(dummy, slotType, isCosmetic = true, allFlattened = false)
                    )
                }
                "getModifiers" -> emptyMap<ResourceLocation, AttributeModifier>()
                "getPermanentModifiers", "getCachedModifiers", "getModifiersByOperation" -> emptySet<AttributeModifier>()
                "serializeNBT", "getSyncTag" -> CompoundTag()
                else -> defaultReturnValue(method.returnType)
            }
        }
    }

    private class DummyDynamicStackHandlerInvocation(
        private val dummy: TrainingDummyEntity,
        private val slotType: String,
        private val isCosmetic: Boolean,
        private val allFlattened: Boolean
    ) : InvocationHandler {
        override fun invoke(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            return try {
                invokeInternal(proxy, method, args)
            } catch (ex: Throwable) {
                logHookFailureOnce("dynHandlerProxy:${method.name}", ex)
                defaultReturnValue(method.returnType)
            }
        }

        private fun invokeInternal(proxy: Any, method: Method, args: Array<out Any?>?): Any? {
            val entries = if (allFlattened) {
                dummy.getCurioSlots()
            } else {
                dummy.getCurioSlots().filter { it.slotType == slotType }.sortedBy { it.slotIndex }
            }
            return when (method.name) {
                "equals" -> proxy === args?.getOrNull(0)
                "hashCode" -> System.identityHashCode(proxy)
                "toString" -> "DummyDynamicStackHandler($slotType,cosmetic=$isCosmetic)"
                "getSlots" -> entries.size
                "getStackInSlot", "getPreviousStackInSlot" -> {
                    val slot = (args?.getOrNull(0) as? Int) ?: return ItemStack.EMPTY
                    val e = entries.getOrNull(slot) ?: return ItemStack.EMPTY
                    if (isCosmetic) e.cosmeticStack else e.stack
                }
                "setStackInSlot" -> {
                    val slot = (args?.getOrNull(0) as? Int) ?: return null
                    val stack = (args?.getOrNull(1) as? ItemStack) ?: ItemStack.EMPTY
                    val e = entries.getOrNull(slot) ?: return null
                    if (isCosmetic) {
                        dummy.setCurioCosmeticStack(e.slotType, e.slotIndex, stack)
                    } else {
                        dummy.setCurioStack(e.slotType, e.slotIndex, stack)
                    }
                    null
                }
                "setPreviousStackInSlot" -> null
                "getSlotLimit" -> 1
                "isItemValid" -> {
                    val slot = (args?.getOrNull(0) as? Int) ?: return false
                    val stack = (args?.getOrNull(1) as? ItemStack) ?: return false
                    val e = entries.getOrNull(slot) ?: return false
                    canEquipInCurioSlot(dummy, e.slotType, e.slotIndex, stack)
                }
                "insertItem" -> args?.getOrNull(1) ?: ItemStack.EMPTY
                "extractItem" -> ItemStack.EMPTY
                "serializeNBT" -> CompoundTag()
                else -> defaultReturnValue(method.returnType)
            }
        }
    }

    private fun defaultReturnValue(returnType: Class<*>): Any? = when {
        returnType == Void.TYPE -> null
        returnType == Boolean::class.javaPrimitiveType -> false
        returnType == Int::class.javaPrimitiveType -> 0
        returnType == Long::class.javaPrimitiveType -> 0L
        returnType == Float::class.javaPrimitiveType -> 0f
        returnType == Double::class.javaPrimitiveType -> 0.0
        returnType == Short::class.javaPrimitiveType -> 0.toShort()
        returnType == Byte::class.javaPrimitiveType -> 0.toByte()
        returnType == Char::class.javaPrimitiveType -> '\u0000'
        returnType == Optional::class.java -> Optional.empty<Any>()
        returnType == NonNullList::class.java -> NonNullList.create<Any>()
        returnType == List::class.java || returnType == Collection::class.java || returnType == Iterable::class.java -> emptyList<Any>()
        returnType == Set::class.java -> emptySet<Any>()
        returnType == Map::class.java -> emptyMap<Any, Any>()
        returnType == Multimap::class.java -> ImmutableMultimap.of<Any, Any>()
        returnType == CompoundTag::class.java -> CompoundTag()
        returnType == ListTag::class.java -> ListTag()
        returnType == ItemStack::class.java -> ItemStack.EMPTY
        returnType == String::class.java -> ""
        returnType.isEnum -> {
            val constants = returnType.enumConstants
            constants?.firstOrNull { (it as? Enum<*>)?.name == "DEFAULT" } ?: constants?.firstOrNull()
        }
        else -> null
    }
}
