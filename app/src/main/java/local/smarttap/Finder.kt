package local.smarttap

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo as Node

class Finder {
    private var cached: Node? = null
    private var cachedAt = 0L
    private var lastWalk = -5000L
    private fun read(n: Node): Battle? {
        if (!n.isVisibleToUser || !n.isEnabled || !n.isClickable ||
            n.packageName?.toString() != Panel.EDGE) return null
        return Panel.read(n.text?.toString().orEmpty(),n.className.toString())
    }

    // A browser may return an empty list for a direct text query. In that case
    // traverse incrementally bounded by node count and time, never on the UI thread.
    fun find(root: Node, valid: () -> Boolean): Pair<Node,Battle>? {
        val last = cached
        if (last != null && last.windowId == root.windowId && now() - cachedAt < 12000 &&
            last.refresh()) {
            read(last)?.let { return last to it }
        }
        cached = null
        lastWalk = if (last != null) -5000L else lastWalk
        val hit = search(root,valid)
        cached = hit?.first
        cachedAt = now()
        return hit
    }

    private fun search(root: Node, valid: () -> Boolean): Pair<Node,Battle>? {
        val matches = root.findAccessibilityNodeInfosByText("战斗状态")
            .mapNotNull { n -> read(n)?.let { n to it } }
        if (matches.isNotEmpty()) return matches.singleOrNull()
        if (now() - lastWalk < 2500) return null
        lastWalk = now()
        val queue = ArrayDeque<Node>()
        queue.add(root)
        var seen = 0
        var result: Pair<Node,Battle>? = null
        while (queue.isNotEmpty() && seen++ < 1800 && valid() && now() - lastWalk < 1600) {
            val n = queue.removeFirst()
            read(n)?.let {
                if (result != null) return null
                result = n to it
            }
            if (n.className.toString() == Panel.CLASS) continue
            for (i in 0 until minOf(n.childCount,1800-seen-queue.size)) {
                if (!valid() || now() - lastWalk >= 1600) return null
                n.getChild(i)?.let(queue::addLast)
            }
        }
        return result.takeIf { queue.isEmpty() }
    }

    fun click(node: Node, active: () -> Node?, valid: () -> Boolean, tap: (Rect) -> Boolean): Boolean {
        val root = active() ?: return false
        if (root.packageName?.toString() != Panel.EDGE || root.windowId != node.windowId) return false
        if (!node.refresh() || read(node) != Battle.MANUAL) return false
        val bounds = Rect().also(node::getBoundsInScreen)
        val viewport = Rect().also(root::getBoundsInScreen)
        return !bounds.isEmpty && viewport.contains(bounds) && valid() && tap(bounds)
    }
}
