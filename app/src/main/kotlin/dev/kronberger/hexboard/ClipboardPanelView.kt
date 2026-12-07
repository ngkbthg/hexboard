package dev.kronberger.hexboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.OverScroller
import dev.kronberger.hexboard.core.ClipItem
import dev.kronberger.hexboard.core.ClipboardHistory
import dev.kronberger.hexboard.core.KeyAction
import dev.kronberger.hexboard.core.Settings
import kotlin.math.abs
import kotlin.math.hypot

/**
 * In-memory clipboard history, swapped in for the keys at their height ([sizeLike]).
 * Shows copied clips for one-tap literal paste, pinning, per-item deletion, clear,
 * and the standard bottom row (`ABC`, `␣`, `⌫`).
 */
class ClipboardPanelView(
    context: Context,
    private val history: () -> ClipboardHistory,
    private val prefs: () -> Prefs,
    private val sizeLike: View,
    private val onAction: (KeyAction) -> Unit,
    private val onPaste: (ClipItem) -> Unit,
    private val onTogglePin: (String) -> Unit,
    private val onDelete: (String) -> Unit,
    private val onClear: () -> Unit,
) : View(context) {

    private enum class PressKind { CLEAR, CARD, PIN, DELETE, BACK, SPACE, BACKSPACE }
    private data class PressTarget(val kind: PressKind, val index: Int = -1)

    private val density = resources.displayMetrics.density
    private val topBarHeight = 44f * density
    private val barHeight = 48f * density
    private val rowHeight = 56f * density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var items: List<ClipItem> = emptyList()
    private var haptics = true

    private var offset = 0f
    private val scroller = OverScroller(context)
    private var velocity: VelocityTracker? = null

    private var insetLeft = 0
    private var insetRight = 0
    private var insetBottom = 0

    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f * density }
    private val itemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f * density }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 17f * density
    }
    private val mutedIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 17f * density
    }
    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 13f * density
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 16f * density
    }
    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 14f * density
    }
    private val barFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val spaceFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pressedFill = Paint(Paint.ANTI_ALIAS_FLAG)

    private var pressed: PressTarget? = null

    init {
        applyPalette(Palette.DARK)
    }

    fun applyPalette(p: Palette) {
        headerPaint.color = p.hint
        itemPaint.color = p.label
        iconPaint.color = p.label
        mutedIconPaint.color = p.hint
        clearPaint.color = p.label
        labelPaint.color = p.label
        emptyPaint.color = p.hint
        barFill.color = p.key
        spaceFill.color = p.space
        cardFill.color = p.key
        pressedFill.color = p.pressed
        setBackgroundColor(p.background)
        invalidate()
    }

    /** Sync items and settings from the service, scrolling back to the top when requested. */
    fun refresh(scrollToTop: Boolean = true) {
        val settings = prefs()
        haptics = settings[Settings.haptics]
        items = history().items
        pressed = null
        scroller.forceFinished(true)
        offset = if (scrollToTop) 0f else offset.coerceIn(0f, maxOffset)
        invalidate()
    }

    private val clearance = Clearance(context, "clipboard")

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (clearance.take(insets)) applyClearance()
        invalidate()
        return insets
    }

    private fun applyClearance() {
        val clear = clearance.current
        insetLeft = clear.left
        insetRight = clear.right
        insetBottom = clear.bottom
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (clearance.refresh()) applyClearance()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), sizeLike.measuredHeight)
    }

    private val contentLeft get() = insetLeft.toFloat()
    private val contentWidth get() = (width - insetLeft - insetRight).toFloat()
    private val listTop get() = topBarHeight
    private val listBottom get() = height - insetBottom - barHeight
    private val maxOffset get() = (items.size * rowHeight - (listBottom - listTop).coerceAtLeast(0f)).coerceAtLeast(0f)

    private fun scrollTo(px: Float) {
        offset = px.coerceIn(0f, maxOffset)
        invalidate()
    }

    private fun clearButtonBounds(): RectF {
        val pad = 8f * density
        val w = 72f * density
        return RectF(contentLeft + contentWidth - pad - w, 6f * density, contentLeft + contentWidth - pad, topBarHeight - 6f * density)
    }

    private fun actionIconWidth() = 38f * density

    override fun onDraw(canvas: Canvas) {
        val lit = pressed
        // Header row: title and Clear button.
        val title = if (items.isEmpty()) "Clipboard" else "Clipboard (${items.size})"
        canvas.drawText(title, contentLeft + 12f * density, baselineFor(headerPaint, topBarHeight / 2f), headerPaint)
        if (items.isNotEmpty()) {
            val clearRect = clearButtonBounds()
            val fill = if (lit?.kind == PressKind.CLEAR) pressedFill else barFill
            canvas.drawRoundRect(clearRect, 8f * density, 8f * density, fill)
            canvas.drawText("Clear", clearRect.centerX(), baselineFor(clearPaint, clearRect.centerY()), clearPaint)
        }

        // Scrollable clip cards (or empty state).
        canvas.save()
        canvas.clipRect(0f, listTop, width.toFloat(), listBottom)
        if (items.isEmpty()) {
            val midY = (listTop + listBottom) / 2f
            val cx = contentLeft + contentWidth / 2f
            canvas.drawText("Clipboard is empty", cx, baselineFor(emptyPaint, midY - 10f * density), emptyPaint)
            canvas.drawText("Copy text or hold C to collect clips", cx, baselineFor(emptyPaint, midY + 12f * density), emptyPaint)
        } else {
            val first = (offset / rowHeight).toInt().coerceAtLeast(0)
            var y = listTop + first * rowHeight - offset
            var i = first
            val sidePad = 8f * density
            val vGap = 4f * density
            val radius = 10f * density
            val iconW = actionIconWidth()
            while (y < listBottom && i < items.size) {
                val item = items[i]
                val card = RectF(contentLeft + sidePad, y + vGap, contentLeft + contentWidth - sidePad, y + rowHeight - vGap)
                val cardLit = lit?.index == i && lit.kind == PressKind.CARD
                canvas.drawRoundRect(card, radius, radius, if (cardLit) pressedFill else cardFill)

                if (lit?.index == i && (lit.kind == PressKind.PIN || lit.kind == PressKind.DELETE)) {
                    val left = if (lit.kind == PressKind.DELETE) card.right - iconW else card.right - iconW * 2f
                    val right = if (lit.kind == PressKind.DELETE) card.right else card.right - iconW
                    canvas.drawRoundRect(RectF(left, card.top, right, card.bottom), radius, radius, pressedFill)
                }

                val deleteX = card.right - iconW / 2f
                val pinX = card.right - iconW * 1.5f
                val midY = card.centerY()

                val previewStart = card.left + 12f * density
                val previewMaxW = (card.right - iconW * 2f - 4f * density - previewStart).coerceAtLeast(0f)
                val prefix = if (item.truncated) "[Trimmed] " else ""
                val singleLine = prefix + collapseNewlines(previewSlice(item.text))
                val shown = ellipsize(singleLine, itemPaint, previewMaxW)
                canvas.drawText(shown, previewStart, baselineFor(itemPaint, midY), itemPaint)

                canvas.drawText(
                    if (item.pinned) "★" else "☆",
                    pinX,
                    baselineFor(if (item.pinned) iconPaint else mutedIconPaint, midY),
                    if (item.pinned) iconPaint else mutedIconPaint,
                )
                canvas.drawText("✕", deleteX, baselineFor(mutedIconPaint, midY), mutedIconPaint)

                y += rowHeight
                i++
            }
        }
        canvas.restore()

        // Bottom row: back to letters, space, delete.
        val top = listBottom + 4f * density
        val bottom = height - insetBottom - 4f * density
        val radius = 8f * density
        val (back, space, delete) = barSlots()
        canvas.drawRoundRect(RectF(back.left, top, back.right, bottom), radius, radius, if (lit?.kind == PressKind.BACK) pressedFill else barFill)
        canvas.drawRoundRect(RectF(space.left, top, space.right, bottom), radius, radius, if (lit?.kind == PressKind.SPACE) pressedFill else spaceFill)
        canvas.drawRoundRect(RectF(delete.left, top, delete.right, bottom), radius, radius, if (lit?.kind == PressKind.BACKSPACE) pressedFill else barFill)
        val mid = (top + bottom) / 2f
        canvas.drawText("ABC", back.centerX(), baselineFor(labelPaint, mid), labelPaint)
        canvas.drawText("⌫", delete.centerX(), baselineFor(labelPaint, mid), labelPaint)
    }

    private fun previewSlice(text: String): String {
        if (text.length <= PREVIEW_MAX_CHARS) return text
        var cut = PREVIEW_MAX_CHARS
        if (cut > 0 && Character.isHighSurrogate(text[cut - 1])) cut--
        return text.substring(0, cut) + "…"
    }

    private fun collapseNewlines(s: String): String = buildString(s.length) {
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            when (ch) {
                '\r' -> {
                    append(" ↵ ")
                    if (i + 1 < s.length && s[i + 1] == '\n') i++
                }
                '\n' -> append(" ↵ ")
                '\t' -> append(' ')
                else -> append(ch)
            }
            i++
        }
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (text.isEmpty() || maxWidth <= 0f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        val ellWidth = paint.measureText(ellipsis)
        val avail = (maxWidth - ellWidth).coerceAtLeast(0f)
        var count = paint.breakText(text, true, avail, null)
        if (count > 0 && count < text.length && Character.isHighSurrogate(text[count - 1])) {
            count--
        }
        return text.take(count) + ellipsis
    }

    private fun barSlots(): Triple<RectF, RectF, RectF> {
        val gap = 4f * density
        val unit = contentWidth / 5f
        fun slot(from: Float, to: Float) = RectF(contentLeft + from * unit + gap, 0f, contentLeft + to * unit - gap, 0f)
        return Triple(slot(0f, 1f), slot(1f, 4f), slot(4f, 5f))
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currY.toFloat())
            postInvalidateOnAnimation()
        }
    }

    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false
    private var cancelledTap = false

    private fun hitTest(x: Float, y: Float): PressTarget? = when {
        y < listTop -> if (items.isNotEmpty() && clearButtonBounds().contains(x, y)) PressTarget(PressKind.CLEAR) else null
        y < listBottom -> {
            val index = ((y - listTop + offset) / rowHeight).toInt()
            if (index !in items.indices) null else {
                val sidePad = 8f * density
                val cardRight = contentLeft + contentWidth - sidePad
                val cardLeft = contentLeft + sidePad
                if (x !in cardLeft..cardRight) null else {
                    val iconW = actionIconWidth()
                    when {
                        x >= cardRight - iconW -> PressTarget(PressKind.DELETE, index)
                        x >= cardRight - iconW * 2f -> PressTarget(PressKind.PIN, index)
                        else -> PressTarget(PressKind.CARD, index)
                    }
                }
            }
        }
        y < height - insetBottom -> {
            val (back, space, _) = barSlots()
            when {
                x < back.right -> PressTarget(PressKind.BACK)
                x < space.right -> PressTarget(PressKind.SPACE)
                else -> PressTarget(PressKind.BACKSPACE)
            }
        }
        else -> null
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                downX = event.x
                downY = event.y
                lastY = event.y
                dragging = false
                cancelledTap = false
                pressed = hitTest(downX, downY)
                invalidate()
                velocity?.recycle()
                velocity = VelocityTracker.obtain().also { it.addMovement(event) }
                if (haptics) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(event)
                val inList = downY in listTop..listBottom
                if (!dragging && !cancelledTap && hypot(event.x - downX, event.y - downY) > touchSlop) {
                    if (inList && abs(event.y - downY) >= abs(event.x - downX)) {
                        dragging = true
                    } else {
                        cancelledTap = true
                    }
                    if (pressed != null) {
                        pressed = null
                        invalidate()
                    }
                }
                if (dragging) scrollTo(offset - (event.y - lastY))
                lastY = event.y
            }
            MotionEvent.ACTION_UP -> {
                velocity?.addMovement(event)
                if (pressed != null) {
                    pressed = null
                    invalidate()
                }
                if (dragging) {
                    velocity?.computeCurrentVelocity(1000)
                    val vy = velocity?.yVelocity ?: 0f
                    scroller.fling(0, offset.toInt(), 0, -vy.toInt(), 0, 0, 0, maxOffset.toInt())
                    postInvalidateOnAnimation()
                } else if (!cancelledTap) {
                    tap(downX, downY)
                    performClick()
                }
                velocity?.recycle()
                velocity = null
            }
            MotionEvent.ACTION_CANCEL -> {
                if (pressed != null) {
                    pressed = null
                    invalidate()
                }
                cancelledTap = false
                velocity?.recycle()
                velocity = null
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    private fun tap(x: Float, y: Float) {
        val target = hitTest(x, y) ?: return
        when (target.kind) {
            PressKind.CLEAR -> {
                onClear()
                refresh(scrollToTop = false)
            }
            PressKind.DELETE -> {
                items.getOrNull(target.index)?.let {
                    onDelete(it.text)
                    refresh(scrollToTop = false)
                }
            }
            PressKind.PIN -> {
                items.getOrNull(target.index)?.let {
                    onTogglePin(it.text)
                    refresh(scrollToTop = false)
                }
            }
            PressKind.CARD -> items.getOrNull(target.index)?.let { onPaste(it) }
            PressKind.BACK -> onAction(KeyAction.Letters)
            PressKind.SPACE -> onAction(KeyAction.Space)
            PressKind.BACKSPACE -> onAction(KeyAction.Delete)
        }
    }

    private companion object {
        const val PREVIEW_MAX_CHARS = 256
    }
}
