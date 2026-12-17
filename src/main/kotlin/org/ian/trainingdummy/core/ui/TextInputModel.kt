package org.ian.trainingdummy.core.ui

import kotlin.math.max
import kotlin.math.min

/**
 * Pure, framework-agnostic single-line text input state supporting cursor movement,
 * shift-selection, Ctrl+A/C/X/V, Home/End, and Ctrl+Backspace/Delete word deletion.
 */
class TextInputModel(initialText: String = "") {
    var text: String = initialText
        private set
    var cursor: Int = initialText.length
        private set
    var selectionAnchor: Int = initialText.length
        private set

    val hasSelection: Boolean
        get() = cursor != selectionAnchor

    val selectionStart: Int
        get() = min(cursor, selectionAnchor)

    val selectionEnd: Int
        get() = max(cursor, selectionAnchor)

    fun selectedText(): String =
        if (hasSelection) text.substring(selectionStart, selectionEnd) else ""

    fun setText(value: String, moveCursorToEnd: Boolean = true) {
        text = value
        cursor = if (moveCursorToEnd) value.length else cursor.coerceIn(0, value.length)
        selectionAnchor = cursor
    }

    fun clear() {
        setText("", moveCursorToEnd = true)
    }

    fun selectAll() {
        selectionAnchor = 0
        cursor = text.length
    }

    fun insertText(inserted: String): Boolean {
        val clean = inserted.filter { it >= ' ' && it != '\u007f' }
        if (clean.isEmpty()) return false
        val start = selectionStart
        val end = selectionEnd
        text = text.substring(0, start) + clean + text.substring(end)
        cursor = start + clean.length
        selectionAnchor = cursor
        return true
    }

    fun deleteSelected(): Boolean {
        if (!hasSelection) return false
        val start = selectionStart
        val end = selectionEnd
        text = text.substring(0, start) + text.substring(end)
        cursor = start
        selectionAnchor = cursor
        return true
    }

    fun backspace(wholeWord: Boolean = false): Boolean {
        if (deleteSelected()) return true
        if (cursor <= 0) return false
        val target = if (wholeWord) prevWordIndex(cursor) else cursor - 1
        text = text.substring(0, target) + text.substring(cursor)
        cursor = target
        selectionAnchor = cursor
        return true
    }

    fun deleteForward(wholeWord: Boolean = false): Boolean {
        if (deleteSelected()) return true
        if (cursor >= text.length) return false
        val target = if (wholeWord) nextWordIndex(cursor) else cursor + 1
        text = text.substring(0, cursor) + text.substring(target)
        selectionAnchor = cursor
        return true
    }

    fun moveCursor(newPos: Int, extendSelection: Boolean = false) {
        cursor = newPos.coerceIn(0, text.length)
        if (!extendSelection) {
            selectionAnchor = cursor
        }
    }

    fun moveLeft(wholeWord: Boolean = false, extendSelection: Boolean = false) {
        if (!extendSelection && hasSelection) {
            moveCursor(selectionStart, extendSelection = false)
            return
        }
        val target = if (wholeWord) prevWordIndex(cursor) else cursor - 1
        moveCursor(target, extendSelection)
    }

    fun moveRight(wholeWord: Boolean = false, extendSelection: Boolean = false) {
        if (!extendSelection && hasSelection) {
            moveCursor(selectionEnd, extendSelection = false)
            return
        }
        val target = if (wholeWord) nextWordIndex(cursor) else cursor + 1
        moveCursor(target, extendSelection)
    }

    fun moveHome(extendSelection: Boolean = false) = moveCursor(0, extendSelection)

    fun moveEnd(extendSelection: Boolean = false) = moveCursor(text.length, extendSelection)

    private fun prevWordIndex(from: Int): Int {
        var idx = from.coerceIn(0, text.length)
        while (idx > 0 && text[idx - 1].isWhitespace()) idx--
        while (idx > 0 && !text[idx - 1].isWhitespace()) idx--
        return idx
    }

    private fun nextWordIndex(from: Int): Int {
        var idx = from.coerceIn(0, text.length)
        while (idx < text.length && text[idx].isWhitespace()) idx++
        while (idx < text.length && !text[idx].isWhitespace()) idx++
        return idx
    }
}
