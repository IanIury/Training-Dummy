package org.ian.trainingdummy.client.ui

import net.minecraft.client.resources.language.I18n
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/**
 * Centralized client-side localization helpers backed by en_us.json / pt_br.json.
 */
object ClientI18n {
    fun tr(key: String, vararg args: Any): String = I18n.get(key, *args)

    fun trIfExists(keyOrText: String): String =
        if (I18n.exists(keyOrText)) I18n.get(keyOrText) else keyOrText

    fun resolveEncodedMessage(encoded: String): String {
        val parts = encoded.split('|')
        val key = parts[0]
        if (!I18n.exists(key)) return encoded
        return if (parts.size > 1) {
            I18n.get(key, *parts.drop(1).toTypedArray())
        } else {
            I18n.get(key)
        }
    }

    fun comp(key: String, vararg args: Any): MutableComponent = Component.translatable(key, *args)
}
