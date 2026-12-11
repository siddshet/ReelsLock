package com.siddshet.reelslock

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Watches the Instagram app and only steps in when a reel is actually opened:
 *  - the bottom-nav Reels tab is tapped/selected  -> taps Home
 *  - a reel is opened full-screen (from feed, Explore, DMs, profile...) -> presses Back
 *
 * Reel previews embedded in the Home feed, Explore grid or DMs are NOT blocked: a reel only
 * counts as "opened" when its player fills most of the screen. Home is never tapped while
 * you're already on it (that's what made the feed refresh).
 *
 * Instagram calls Reels "clips" internally, so its view ids look like
 * com.instagram.android:id/clips_tab and com.instagram.android:id/clips_viewer_...
 * If an Instagram update breaks detection, set DEBUG = true, open Reels, and read
 * Logcat (filter: ReelsLock) to find the new ids, then update the lists below.
 */
class ReelsBlockerService : AccessibilityService() {

    companion object {
        private const val TAG = "ReelsLock"
        private const val INSTAGRAM = "com.instagram.android"

        /** true = print Instagram's on-screen view tree to Logcat (for tuning detection). */
        private const val DEBUG = false

        /** Partial view-id matches for the full-screen Reels viewer. */
        private val REELS_VIEWER_IDS = listOf("clips_viewer", "clips_video_container", "reel_viewer")

        private const val REELS_TAB_ID_SUFFIX = ":id/clips_tab"
        private const val HOME_TAB_ID_SUFFIX = ":id/feed_tab"
        private const val REELS_LABEL = "Reels"
        private const val HOME_LABEL = "Home"

        /** A reel player must be at least this tall (fraction of screen) to count as opened. */
        private const val FULLSCREEN_FRACTION = 0.75f
        /** The bottom nav bar lives in the bottom part of the screen. */
        private const val BOTTOM_NAV_FRACTION = 0.85f

        private const val MAX_NODES = 2500
        private const val COOLDOWN_MS = 1500L      // min gap between two blocks (avoids double Back)
        private const val SCAN_INTERVAL_MS = 250L  // throttle for content-change scans
        private const val DUMP_INTERVAL_MS = 2000L
    }

    private var lastBlockAt = 0L
    private var lastScanAt = 0L
    private var lastDumpAt = 0L
    private var toast: Toast? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "Reels blocker connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.packageName?.toString() != INSTAGRAM) return
        if (!Prefs.isLocked(this)) return

        val now = SystemClock.uptimeMillis()
        if (now - lastBlockAt < COOLDOWN_MS) return

        // 1) Fast path: the user tapped the Reels tab.
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_VIEW_CLICKED || type == AccessibilityEvent.TYPE_VIEW_SELECTED) {
            val source = event.source
            if (source != null && isReelsTab(source)) {
                block("tapped Reels tab")
                return
            }
        }

        // 2) Scan the screen (throttled, because Reels fires content changes constantly).
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && now - lastScanAt < SCAN_INTERVAL_MS) return
        lastScanAt = now

        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != INSTAGRAM) return

        if (DEBUG && now - lastDumpAt > DUMP_INTERVAL_MS) {
            lastDumpAt = now
            dumpTree(root)
        }

        val match = firstMatch(root) { node ->
            isFullScreenReel(node) || (node.isSelected && isReelsTab(node))
        }
        if (match != null) {
            block("reel opened (${match.viewIdResourceName ?: match.contentDescription})")
        }
    }

    override fun onInterrupt() = Unit

    // ---------------------------------------------------------------- detection

    private val screenHeight: Int get() = resources.displayMetrics.heightPixels

    private fun boundsOf(node: AccessibilityNodeInfo): Rect = Rect().also { node.getBoundsInScreen(it) }

    /** A Reels player that fills the screen, i.e. a reel the user actually opened. */
    private fun isFullScreenReel(node: AccessibilityNodeInfo): Boolean {
        val id = node.viewIdResourceName ?: return false
        if (!node.isVisibleToUser || REELS_VIEWER_IDS.none { id.contains(it) }) return false
        return boundsOf(node).height() >= screenHeight * FULLSCREEN_FRACTION
    }

    /** The Reels tab in Instagram's bottom navigation bar (not the Reels tab on a profile). */
    private fun isReelsTab(node: AccessibilityNodeInfo): Boolean {
        val id = node.viewIdResourceName.orEmpty()
        if (id.endsWith(REELS_TAB_ID_SUFFIX)) return true
        if (!labelOf(node).equals(REELS_LABEL, ignoreCase = true)) return false
        return boundsOf(node).top >= screenHeight * BOTTOM_NAV_FRACTION
    }

    private fun isHomeTab(node: AccessibilityNodeInfo): Boolean {
        val id = node.viewIdResourceName.orEmpty()
        if (id.endsWith(HOME_TAB_ID_SUFFIX)) return true
        return labelOf(node).equals(HOME_LABEL, ignoreCase = true)
    }

    private fun labelOf(node: AccessibilityNodeInfo): String =
        (node.contentDescription ?: node.text)?.toString()?.trim().orEmpty()

    /** Breadth-first search over the view tree, capped so it stays fast. */
    private fun firstMatch(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val node = queue.removeFirst()
            visited++
            if (predicate(node)) return node
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.addLast(it) }
            }
        }
        return null
    }

    // ---------------------------------------------------------------- blocking

    private fun block(reason: String) {
        lastBlockAt = SystemClock.uptimeMillis()
        Log.i(TAG, "Blocking: $reason")
        Prefs.recordBlock(this)

        // On the Reels tab itself -> tap Home (safe: we're not on Home, so no feed refresh).
        // A reel opened from the feed / Explore / DMs / a profile -> press Back, which returns
        // you to exactly where you were.
        val root = rootInActiveWindow
        val onReelsTab = root != null &&
            firstMatch(root) { it.isSelected && isReelsTab(it) } != null

        val tappedHome = onReelsTab && root?.let { r ->
            firstMatch(r) { it.isVisibleToUser && isHomeTab(it) }
        }?.let { clickableAncestor(it) }
            ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

        if (!tappedHome) performGlobalAction(GLOBAL_ACTION_BACK)

        showToast()
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        var hops = 0
        while (current != null && !current.isClickable && hops < 5) {
            current = current.parent
            hops++
        }
        return current?.takeIf { it.isClickable }
    }

    private fun showToast() {
        toast?.cancel()
        toast = Toast.makeText(this, "Reels are locked 🔒", Toast.LENGTH_SHORT).also { it.show() }
    }

    // ---------------------------------------------------------------- debug

    private fun dumpTree(root: AccessibilityNodeInfo) {
        Log.d(TAG, "===== Instagram view tree =====")
        var count = 0
        fun walk(node: AccessibilityNodeInfo, depth: Int) {
            if (count++ > 400 || depth > 40) return
            Log.d(
                TAG,
                "  ".repeat(depth) +
                    "${node.className?.toString()?.substringAfterLast('.')} " +
                    "id=${node.viewIdResourceName} desc=${node.contentDescription} " +
                    "text=${node.text} selected=${node.isSelected}"
            )
            for (i in 0 until node.childCount) node.getChild(i)?.let { walk(it, depth + 1) }
        }
        walk(root, 0)
    }
}
