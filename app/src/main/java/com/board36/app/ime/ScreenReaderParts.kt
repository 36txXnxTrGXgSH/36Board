package com.board36.app.ime

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeProvider

/**
 * Une partie dessinée d'une vue (touche, proposition, emoji), telle que la lit TalkBack.
 * [actions] : gestes sans équivalent simple au lecteur d'écran, proposés dans son menu
 * (accents d'un appui long, « ne plus proposer »).
 */
class ScreenReaderPart(
    val id: Int,
    val label: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    /** Touche d'écriture : le lecteur d'écran peut la valider quand le doigt se lève. */
    val typing: Boolean = false,
    val selected: Boolean = false,
    val actions: List<String> = emptyList()
)

/**
 * Rend lisibles au lecteur d'écran des vues entièrement dessinées sur un `Canvas`. Sans cela,
 * TalkBack ne voit qu'un rectangle vide : le clavier était inutilisable par une personne aveugle.
 *
 * La vue décrit ses parties, cette classe en fait des éléments d'accessibilité : lecture au
 * passage du doigt, double appui pour valider, actions en plus. Aucune dépendance ajoutée.
 */
class ScreenReaderParts(private val view: View, private val host: Host) : AccessibilityNodeProvider() {

    interface Host {
        fun parts(): List<ScreenReaderPart>

        /** Appui sur la partie [id], ou sur l'action n° [action] de son menu. */
        fun onPart(id: Int, action: Int?)

        /** Peut-on faire défiler, vers la suite ou le début ? */
        fun canScroll(forward: Boolean): Boolean = false
        fun scroll(forward: Boolean) {}
    }

    private val manager = view.context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    private var focused = NONE
    private var hovered = NONE

    /** À appeler quand les parties changent : le lecteur d'écran relit la vue. */
    fun changed() {
        if (focused != NONE || hovered != NONE) {
            // une partie disparue n'est plus sélectionnée : à son retour, elle doit pouvoir l'être
            val ids = host.parts().mapTo(HashSet()) { it.id }
            if (focused !in ids) focused = NONE
            if (hovered !in ids) hovered = NONE
        }
        if (!manager.isEnabled || view.parent == null) return
        val e = event(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        e.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
        e.setSource(view)
        view.parent.requestSendAccessibilityEvent(view, e)
    }

    /** Le doigt explore l'écran : dire la partie survolée. */
    fun onHover(e: MotionEvent): Boolean {
        if (!manager.isTouchExplorationEnabled) return false
        val now = if (e.actionMasked == MotionEvent.ACTION_HOVER_EXIT) NONE
        else host.parts().firstOrNull { e.x >= it.left && e.x < it.right && e.y >= it.top && e.y < it.bottom }?.id ?: NONE
        if (now != hovered) {
            val before = hovered
            hovered = now
            if (now != NONE) send(now, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
            if (before != NONE) send(before, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
        }
        return true
    }

    override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
        if (id == HOST_VIEW_ID) {
            val node = newNode(id)
            view.onInitializeAccessibilityNodeInfo(node)
            for (p in host.parts()) node.addChild(view, p.id)
            val forward = host.canScroll(true)
            val backward = host.canScroll(false)
            node.isScrollable = forward || backward
            if (forward) node.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
            if (backward) node.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
            return node
        }
        val p = host.parts().firstOrNull { it.id == id } ?: return null
        val node = newNode(id)
        node.packageName = view.context.packageName
        node.className = "android.widget.Button"
        node.contentDescription = p.label
        node.setParent(view)
        val at = IntArray(2).also(view::getLocationOnScreen)
        val r = Rect(p.left.toInt(), p.top.toInt(), p.right.toInt(), p.bottom.toInt())
        @Suppress("DEPRECATION")      // encore lu par les lecteurs d'écran d'Android 8 et 9
        node.setBoundsInParent(r)
        r.offset(at[0], at[1])
        node.setBoundsInScreen(r)
        node.isVisibleToUser = view.isShown
        node.isEnabled = true
        node.isClickable = true
        node.isFocusable = true
        node.isSelected = p.selected
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) node.isTextEntryKey = p.typing
        node.addAction(AccessibilityAction.ACTION_CLICK)
        node.isAccessibilityFocused = focused == id
        node.addAction(if (focused == id) AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
            else AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
        p.actions.forEachIndexed { i, name -> node.addAction(AccessibilityAction(FIRST_EXTRA + i, name)) }
        return node
    }

    override fun performAction(id: Int, action: Int, arguments: Bundle?): Boolean {
        if (id == HOST_VIEW_ID) {
            val forward = action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            if (forward || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                if (!host.canScroll(forward)) return false
                host.scroll(forward)
                changed()
                return true
            }
            return view.performAccessibilityAction(action, arguments)
        }
        if (action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS) {
            // même si la partie vient de disparaître
            if (focused != id) return false
            send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
            focused = NONE
            return true
        }
        val p = host.parts().firstOrNull { it.id == id } ?: return false
        when (action) {
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                if (focused == id) return false
                focused = id
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
            }
            AccessibilityNodeInfo.ACTION_CLICK -> {
                send(id, AccessibilityEvent.TYPE_VIEW_CLICKED)
                host.onPart(id, null)
            }
            else -> {
                if (action - FIRST_EXTRA !in p.actions.indices) return false
                host.onPart(id, action - FIRST_EXTRA)
            }
        }
        return true
    }

    override fun findFocus(focus: Int): AccessibilityNodeInfo? =
        if (focus == AccessibilityNodeInfo.FOCUS_ACCESSIBILITY && focused != NONE) createAccessibilityNodeInfo(focused) else null

    private fun send(id: Int, type: Int) {
        if (!manager.isEnabled || view.parent == null) return
        val e = event(type)
        host.parts().firstOrNull { it.id == id }?.let { e.contentDescription = it.label }
        e.isEnabled = true
        e.setSource(view, id)
        view.parent.requestSendAccessibilityEvent(view, e)
    }

    @Suppress("DEPRECATION")          // les constructeurs n'existent qu'à partir d'Android 11
    private fun event(type: Int): AccessibilityEvent = AccessibilityEvent.obtain(type).apply {
        packageName = view.context.packageName
        className = "android.widget.Button"
    }

    @Suppress("DEPRECATION")
    private fun newNode(id: Int): AccessibilityNodeInfo =
        if (id == HOST_VIEW_ID) AccessibilityNodeInfo.obtain(view) else AccessibilityNodeInfo.obtain(view, id)

    companion object {
        private const val NONE = Int.MIN_VALUE

        /** Android réserve les petits numéros à ses propres actions. */
        private const val FIRST_EXTRA = 0x36000000

        /**
         * Durée d'un appui long : celle du clavier, sauf si la personne en a demandé une plus
         * longue dans les réglages d'accessibilité d'Android.
         */
        fun longPressMs(usual: Long): Long {
            val asked = ViewConfiguration.getLongPressTimeout().toLong()
            return if (asked > ANDROID_LONG_PRESS) maxOf(usual, asked) else usual
        }

        private const val ANDROID_LONG_PRESS = 500L
    }
}
