package org.ian.trainingdummy.client.compat

import com.mojang.blaze3d.vertex.PoseStack
import net.minecraft.client.model.EntityModel
import net.minecraft.client.renderer.MultiBufferSource
import net.minecraft.client.renderer.entity.RenderLayerParent
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.neoforged.fml.ModList
import org.ian.trainingdummy.platform.TrainingDummyMod
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

/**
 * Client-only reflection bridge to Curios's CuriosRendererRegistry & ICurioRenderer
 * (soft-dependency, safe when Curios is absent).
 */
object CuriosClientRenderCompat {

    private var initialized = false
    private var available = false

    private var mGetRendererByItem: Method? = null
    private var mGetRendererByStack: Method? = null
    private var mICurioRendererRender: Method? = null
    private var slotContextCtor: Constructor<*>? = null

    private val loggedFailedItems = ConcurrentHashMap.newKeySet<Item>()

    fun isAvailable(): Boolean {
        if (!initialized) {
            initialized = true
            if (ModList.get().isLoaded("curios")) {
                initReflection()
            }
        }
        return available
    }

    private fun initReflection() {
        try {
            val registryCls = Class.forName("top.theillusivec4.curios.api.client.CuriosRendererRegistry")
            val iRendererCls = Class.forName("top.theillusivec4.curios.api.client.ICurioRenderer")
            val slotCtxCls = Class.forName("top.theillusivec4.curios.api.SlotContext")

            mGetRendererByItem = runCatching {
                registryCls.getMethod("getRenderer", Item::class.java)
            }.getOrNull()
            mGetRendererByStack = runCatching {
                registryCls.getMethod("getRenderer", ItemStack::class.java)
            }.getOrNull()

            slotContextCtor = slotCtxCls.getConstructor(
                String::class.java,
                LivingEntity::class.java,
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType
            )

            mICurioRendererRender = iRendererCls.getMethod(
                "render",
                ItemStack::class.java,
                slotCtxCls,
                PoseStack::class.java,
                RenderLayerParent::class.java,
                MultiBufferSource::class.java,
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
                Float::class.javaPrimitiveType
            )

            available = (mGetRendererByItem != null || mGetRendererByStack != null) &&
                mICurioRendererRender != null &&
                slotContextCtor != null
        } catch (ex: Throwable) {
            TrainingDummyMod.LOGGER.warn("Curios client renderer bridge failed to initialize", ex)
            available = false
        }
    }

    fun getRenderer(stack: ItemStack): Any? {
        if (!isAvailable() || stack.isEmpty) return null
        val opt = runCatching {
            (mGetRendererByStack?.invoke(null, stack) as? Optional<*>)
                ?: (mGetRendererByItem?.invoke(null, stack.item) as? Optional<*>)
        }.getOrNull() ?: return null
        return if (opt.isPresent) opt.get() else null
    }

    fun <T : LivingEntity, M : EntityModel<T>> renderCurio(
        stack: ItemStack,
        slotType: String,
        slotIndex: Int,
        entity: T,
        poseStack: PoseStack,
        renderLayerParent: RenderLayerParent<T, M>,
        bufferSource: MultiBufferSource,
        packedLight: Int,
        limbSwing: Float,
        limbSwingAmount: Float,
        partialTick: Float,
        ageInTicks: Float,
        netHeadYaw: Float,
        headPitch: Float,
        isCosmetic: Boolean = false
    ): Boolean {
        if (!isAvailable() || stack.isEmpty) return false
        val renderer = getRenderer(stack) ?: return false
        val slotCtx = runCatching {
            slotContextCtor?.newInstance(slotType, entity, slotIndex, isCosmetic, true)
        }.getOrNull() ?: return false

        return try {
            mICurioRendererRender?.invoke(
                renderer,
                stack,
                slotCtx,
                poseStack,
                renderLayerParent,
                bufferSource,
                packedLight,
                limbSwing,
                limbSwingAmount,
                partialTick,
                ageInTicks,
                netHeadYaw,
                headPitch
            )
            true
        } catch (ex: Throwable) {
            if (loggedFailedItems.add(stack.item)) {
                TrainingDummyMod.LOGGER.debug(
                    "Curio renderer {} failed on TrainingDummyEntity for slot {}: {}",
                    renderer.javaClass.name,
                    slotType,
                    ex.message
                )
            }
            false
        }
    }
}
