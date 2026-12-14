package app.pinnace.android.ui.remote

import android.content.Context
import android.text.Editable
import android.text.InputType
import android.text.Selection
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/**
 * Pure buffer-splitting helpers for [RemoteInputConnection], extracted so the commit and deletion
 * rules can be unit-tested on the JVM without Android's `InputMethodManager`.
 */
internal object RemoteImeRules {

    /**
     * Splits [text] at [composingStart] (when `composingStart >= 0 && composingEnd >= 0`).
     * Anything before the active composing span has already been committed by the IME and should
     * be sent to the Mac immediately; without an active composing span the whole buffer is committed.
     */
    fun committedLength(
        length: Int,
        composingStart: Int,
        composingEnd: Int,
    ): Int {
        if (length <= 0) return 0
        return if (composingStart >= 0 && composingEnd >= 0) {
            composingStart.coerceIn(0, length)
        } else {
            length
        }
    }

    /**
     * Splits a backward deletion of [beforeLength] units into the portion satisfied inside the
     * local composing buffer ([inBuffer]) and the remaining Backspace taps to send to the Mac
     * ([toHost]).
     */
    fun splitBackwardDelete(beforeLength: Int, bufferAvailable: Int): DeleteSplit {
        val requested = beforeLength.coerceAtLeast(0)
        val available = bufferAvailable.coerceAtLeast(0)
        val inBuffer = minOf(requested, available)
        return DeleteSplit(inBuffer = inBuffer, toHost = requested - inBuffer)
    }

    data class DeleteSplit(val inBuffer: Int, val toHost: Int)
}

/**
 * Transparent editor host that connects Android's IME directly to the Mac session without any
 * visible intermediate text field.
 *
 * Composing text (such as Pinyin before selecting a candidate) stays in [BaseInputConnection]'s
 * local `Editable`. As soon as the IME commits text (e.g. via space or candidate tap), it is
 * forwarded immediately to [onCommitText] and cleared from the local buffer without restarting input.
 */
internal class RemoteImeView(
    context: Context,
    var onCommitText: (String) -> Unit,
    var onKeyEvent: (keyCode: Int, unicodeChar: Int, down: Boolean) -> Unit,
) : View(context) {

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_ENTER_ACTION or
            EditorInfo.IME_ACTION_NONE
        return RemoteInputConnection(
            targetView = this,
            onCommitText = { text -> onCommitText(text) },
            onKeyEvent = { code, unicode, down -> onKeyEvent(code, unicode, down) },
        )
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isSystemKey(keyCode)) return super.onKeyDown(keyCode, event)
        onKeyEvent(keyCode, event.unicodeChar, true)
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (isSystemKey(keyCode)) return super.onKeyUp(keyCode, event)
        onKeyEvent(keyCode, event.unicodeChar, false)
        return true
    }

    fun showKeyboard() {
        requestFocus()
        post {
            if (requestFocus()) {
                context.getSystemService(InputMethodManager::class.java)
                    ?.showSoftInput(this, 0)
            }
        }
    }

    fun hideKeyboard() {
        context.getSystemService(InputMethodManager::class.java)
            ?.hideSoftInputFromWindow(windowToken, 0)
        // `hideSoftInputFromWindow` is a no-op once this view is detached, which leaves the IME
        // on screen without an input connection. The window's insets controller hides it
        // regardless of this view's attachment state.
        windowInsetsController?.hide(WindowInsets.Type.ime())
        clearFocus()
    }
}

private fun isSystemKey(keyCode: Int): Boolean =
    keyCode == KeyEvent.KEYCODE_BACK ||
        keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
        keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

private class RemoteInputConnection(
    private val targetView: View,
    private val onCommitText: (String) -> Unit,
    private val onKeyEvent: (keyCode: Int, unicodeChar: Int, down: Boolean) -> Unit,
) : BaseInputConnection(targetView, true) {

    private var batchDepth = 0
    private var swallowedDelDown = false

    private val imm: InputMethodManager?
        get() = targetView.context.getSystemService(InputMethodManager::class.java)

    override fun beginBatchEdit(): Boolean {
        batchDepth++
        return super.beginBatchEdit()
    }

    override fun endBatchEdit(): Boolean {
        val result = super.endBatchEdit()
        if (batchDepth > 0) batchDepth--
        if (batchDepth == 0) flushCommitted()
        return result
    }

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        val result = super.commitText(text, newCursorPosition)
        if (batchDepth == 0) flushCommitted()
        return result
    }

    override fun finishComposingText(): Boolean {
        val result = super.finishComposingText()
        if (batchDepth == 0) flushCommitted()
        return result
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        val content = editable
        val cursor = if (content != null) Selection.getSelectionStart(content).coerceAtLeast(0) else 0
        val split = RemoteImeRules.splitBackwardDelete(beforeLength, cursor)
        val result = if (split.inBuffer > 0 || afterLength > 0) {
            super.deleteSurroundingText(split.inBuffer, afterLength)
        } else {
            true
        }
        sendKeyTaps(KeyEvent.KEYCODE_DEL, split.toHost)
        return result
    }

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
        val content = editable
        val cursor = if (content != null) Selection.getSelectionStart(content).coerceAtLeast(0) else 0
        val availableCodePoints = if (content != null && cursor > 0) {
            Character.codePointCount(content, 0, cursor)
        } else {
            0
        }
        val split = RemoteImeRules.splitBackwardDelete(beforeLength, availableCodePoints)
        val result = if (split.inBuffer > 0 || afterLength > 0) {
            super.deleteSurroundingTextInCodePoints(split.inBuffer, afterLength)
        } else {
            true
        }
        sendKeyTaps(KeyEvent.KEYCODE_DEL, split.toHost)
        return result
    }

    override fun sendKeyEvent(event: KeyEvent): Boolean {
        if (handleLegacyMultipleKeyEvent(event)) return true
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) {
            return false
        }
        if (isSystemKey(event.keyCode)) return false

        val isDown = event.action == KeyEvent.ACTION_DOWN
        if (event.keyCode == KeyEvent.KEYCODE_DEL) {
            if (isDown) {
                val content = editable
                val cursor = if (content != null) {
                    Selection.getSelectionStart(content).coerceAtLeast(0)
                } else {
                    0
                }
                if (content != null && cursor > 0) {
                    swallowedDelDown = true
                    super.deleteSurroundingText(1, 0)
                    notifySelection(content)
                    return true
                }
                swallowedDelDown = false
            } else if (swallowedDelDown) {
                swallowedDelDown = false
                return true
            }
        }

        if (isDown && event.keyCode == KeyEvent.KEYCODE_ENTER) {
            finishComposingText()
        }
        onKeyEvent(event.keyCode, event.unicodeChar, isDown)
        return true
    }

    override fun performEditorAction(actionCode: Int): Boolean {
        finishComposingText()
        sendKeyTaps(KeyEvent.KEYCODE_ENTER, 1)
        return true
    }

    private fun flushCommitted() {
        val content: Editable = editable ?: return
        val compStart = getComposingSpanStart(content)
        val compEnd = getComposingSpanEnd(content)
        val commitEnd = RemoteImeRules.committedLength(content.length, compStart, compEnd)
        if (commitEnd <= 0) return

        val committed = content.subSequence(0, commitEnd).toString()
        content.delete(0, commitEnd)
        if (committed.isNotEmpty()) {
            onCommitText(committed)
        }
        notifySelection(content)
    }

    private fun notifySelection(content: Editable) {
        val selStart = Selection.getSelectionStart(content).coerceAtLeast(0)
        val selEnd = Selection.getSelectionEnd(content).coerceAtLeast(0)
        imm?.updateSelection(
            targetView,
            selStart,
            selEnd,
            getComposingSpanStart(content),
            getComposingSpanEnd(content),
        )
    }

    @Suppress("DEPRECATION")
    private fun handleLegacyMultipleKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_MULTIPLE) return false
        val chars = event.characters
        if (!chars.isNullOrEmpty()) {
            finishComposingText()
            onCommitText(chars)
        }
        return true
    }

    private fun sendKeyTaps(keyCode: Int, count: Int) {
        repeat(count.coerceAtLeast(0)) {
            onKeyEvent(keyCode, 0, true)
            onKeyEvent(keyCode, 0, false)
        }
    }
}
