package local.smarttap

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node

class Finder {
    private var cached: Node? = null
    private var path: IntArray? = null
    private var lastWalk = -5000L

    private fun read(n: Node): Battle? {
        if (n.className?.toString() != Panel.CLASS || !n.isVisibleToUser || !n.isEnabled ||
            !n.isClickable || n.packageName?.toString() != Panel.EDGE) return null
        return Panel.read(n.text?.toString().orEmpty(),Panel.CLASS)
    }

    private fun fresh(n: Node): Pair<Node,Battle>? = try {
        if (n.refresh()) read(n)?.let { n to it } else null
    } catch (_: RuntimeException) { null }

    fun find(root: Node, valid: () -> Boolean): Pair<Node,Battle>? {
        val last = cached
        if (last != null && last.windowId == root.windowId) fresh(last)?.let { return it }
        cached = null
        // Chromium may recreate the web subtree between rounds. The previous
        // route is only a hint: re-read and validate the new node every time.
        val hit = follow(root,valid) ?: search(root,valid)
        cached = hit?.first
        return hit
    }

    private fun follow(root: Node, valid: () -> Boolean): Pair<Node,Battle>? {
        val steps = path ?: return null
        var n = root
        for (step in steps) {
            if (!valid() || step >= n.childCount) return null
            n = n.getChild(step) ?: return null
        }
        return fresh(n)
    }

    private class Visit(val node: Node, val parent: Visit?, val index: Int) {
        fun route() = generateSequence(this) { it.parent }.takeWhile { it.parent != null }
            .map { it.index }.toList().asReversed().toIntArray()
    }

    private fun search(root: Node, valid: () -> Boolean): Pair<Node,Battle>? {
        val matches = root.findAccessibilityNodeInfosByText("战斗状态")
            .filter { it.className?.toString() == Panel.CLASS }.mapNotNull(::fresh)
        if (matches.isNotEmpty()) return matches.singleOrNull()
        if (now() - lastWalk < 450) return null
        lastWalk = now()
        val queue = ArrayDeque<Visit>()
        queue.add(Visit(root,null,0))
        var seen = 0
        var result: Visit? = null
        while (queue.isNotEmpty()) {
            if (!valid() || ++seen > 1800 || now()-lastWalk > 850) return null
            val current = queue.removeFirst()
            val n = current.node
            if (n.className?.toString() == Panel.CLASS) {
                if (read(n) != null) {
                    if (result != null) return null
                    result = current
                }
                continue
            }
            val size = n.childCount
            if (size > 1800-seen-queue.size) return null
            for (i in 0 until size) {
                if (!valid() || now()-lastWalk > 850) return null
                n.getChild(i)?.let { queue.addLast(Visit(it,current,i)) }
            }
        }
        val found = result ?: return null
        path = found.route()
        return fresh(found.node)
    }

    fun click(node: Node, active: () -> Node?, valid: () -> Boolean, tap: (Rect) -> Boolean): Boolean {
        val root = active() ?: return false
        if (root.packageName?.toString() != Panel.EDGE || root.windowId != node.windowId) return false
        if (fresh(node)?.second != Battle.MANUAL) return false
        val bounds = Rect().also(node::getBoundsInScreen)
        val viewport = Rect().also(root::getBoundsInScreen)
        return !bounds.isEmpty && viewport.contains(bounds) && valid() && tap(bounds)
    }
}
