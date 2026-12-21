/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.desktop.window

import com.metrolist.desktop.utils.AppLogger
import com.metrolist.desktop.window.jna.windowsDisplayChanges
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.platform.win32.COM.Unknown
import com.sun.jna.platform.win32.Guid.GUID
import com.sun.jna.platform.win32.Ole32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WTypes
import com.sun.jna.platform.win32.WinDef.HWND
import com.sun.jna.platform.win32.WinDef.RECT
import com.sun.jna.platform.win32.WinGDI
import com.sun.jna.platform.win32.WinNT.HANDLE
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.ByteByReference
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.awt.Rectangle
import java.awt.Window
import java.awt.geom.Area

private const val EVENT_SYSTEM_FOREGROUND = 0x0003
private const val EVENT_SYSTEM_MOVESIZESTART = 0x000A
private const val EVENT_SYSTEM_MOVESIZEEND = 0x000B
private const val EVENT_SYSTEM_MINIMIZESTART = 0x0016
private const val EVENT_SYSTEM_MINIMIZEEND = 0x0017
private const val EVENT_SYSTEM_DESKTOPSWITCH = 0x0020
private const val EVENT_OBJECT_DESTROY = 0x8001
private const val EVENT_OBJECT_REORDER = 0x8004
private const val EVENT_OBJECT_STATECHANGE = 0x800A
private const val EVENT_OBJECT_LOCATIONCHANGE = 0x800B
private const val EVENT_OBJECT_CLOAKED = 0x8017
private const val EVENT_OBJECT_UNCLOAKED = 0x8018
private const val WINEVENT_OUTOFCONTEXT = 0
private const val DWMWA_EXTENDED_FRAME_BOUNDS = 9
private const val DWMWA_CLOAKED = 14

@Suppress("ktlint:standard:function-naming")
private interface Dwm : StdCallLibrary {
    fun DwmGetWindowAttribute(
        hwnd: HWND,
        attribute: Int,
        value: RECT,
        size: Int,
    ): Int

    fun DwmGetWindowAttribute(
        hwnd: HWND,
        attribute: Int,
        value: IntByReference,
        size: Int,
    ): Int
}

@Suppress("ktlint:standard:function-naming")
private interface WindowRegions : StdCallLibrary {
    fun GetWindowRgnBox(
        hwnd: HWND,
        bounds: RECT,
    ): Int
}

private val dwm by lazy { Native.load("dwmapi", Dwm::class.java) }
private val regions by lazy { Native.load("user32", WindowRegions::class.java) }
private val user = User32.INSTANCE

// The taskbar thread already provides both a COM apartment and a Win32 message loop.
// Out-of-context hooks must be removed on the same thread that installed them.
internal fun windowUncovered(window: Window): Flow<Boolean> {
    val hwnd = HWND(Native.getWindowPointer(window))
    return channelFlow<Boolean> {
        val tracker = WindowOcclusion(hwnd)
        try {
            launch { windowsDisplayChanges.collect { tracker.changed() } }
            tracker.start()
            while (true) {
                send(tracker.isUncovered())
                tracker.awaitChange()
            }
        } finally {
            tracker.close()
        }
    }.flowOn(windowsTaskbarExecutor.asCoroutineDispatcher())
        .distinctUntilChanged()
        .catch { error ->
            if (error !is Exception && error !is LinkageError) throw error
            AppLogger.warning("WindowOcclusion", "Window visibility unavailable", error)
            emit(false)
        }
}

private class WindowOcclusion(
    private val target: HWND,
) {
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val hooks = mutableListOf<HANDLE>()
    private val locationHooks = mutableMapOf<Int, HANDLE>()
    private val threads = mutableSetOf<Int>()
    private val windows = mutableSetOf<HWND>()
    private val desktopWindow = user.GetDesktopWindow()
    private val desktop = VirtualDesktopManager.create()
    private var hookFailed = false
    private val bounds = RECT()
    private val region = RECT()
    private val cloaked = IntByReference()
    private val alpha = ByteByReference()
    private val flags = IntByReference()

    private val callback =
        WinUser.WinEventProc { _, event, window, objectId, childId, _, _ ->
            val id = event.toInt()
            if (id < EVENT_OBJECT_DESTROY || (id == EVENT_OBJECT_REORDER && window == desktopWindow) ||
                (objectId.toInt() == 0 && childId.toInt() == 0)
            ) {
                when (id) {
                    EVENT_OBJECT_DESTROY, EVENT_OBJECT_LOCATIONCHANGE, EVENT_OBJECT_STATECHANGE -> if (window in windows) changed()
                    else -> changed()
                }
            }
        }

    fun changed() {
        changes.trySend(Unit)
    }

    suspend fun awaitChange() {
        // Fall back to occasional checks only if Windows refused an event hook.
        if (hookFailed) withTimeoutOrNull(5000L) { changes.receive() } else changes.receive()
        delay(100L)
        changes.tryReceive()
    }

    private fun hook(
        first: Int,
        last: Int = first,
        thread: Int = 0,
    ): HANDLE? {
        val handle = user.SetWinEventHook(first, last, null, callback, 0, thread, WINEVENT_OUTOFCONTEXT)
        if (handle == null && !hookFailed) {
            hookFailed = true
            AppLogger.warning("WindowOcclusion", "Cannot observe window event $first, error ${Native.getLastError()}")
        }
        return handle
    }

    fun start() {
        hook(EVENT_SYSTEM_FOREGROUND)?.let(hooks::add)
        hook(EVENT_SYSTEM_MOVESIZESTART, EVENT_SYSTEM_MOVESIZEEND)?.let(hooks::add)
        hook(EVENT_SYSTEM_MINIMIZESTART, EVENT_SYSTEM_MINIMIZEEND)?.let(hooks::add)
        hook(EVENT_SYSTEM_DESKTOPSWITCH)?.let(hooks::add)
        hook(EVENT_OBJECT_DESTROY, EVENT_OBJECT_REORDER)?.let(hooks::add)
        hook(EVENT_OBJECT_CLOAKED, EVENT_OBJECT_UNCLOAKED)?.let(hooks::add)
    }

    fun close() {
        hooks.forEach { user.UnhookWinEvent(it) }
        locationHooks.values.forEach { user.UnhookWinEvent(it) }
        desktop?.Release()
        changes.close()
    }

    // Location events can be very frequent. Only subscribe to threads with relevant top-level windows.
    private fun watch(window: HWND) {
        windows.add(window)
        val thread = user.GetWindowThreadProcessId(window, null)
        if (thread != 0 && threads.add(thread) && thread !in locationHooks) {
            hook(EVENT_OBJECT_STATECHANGE, EVENT_OBJECT_LOCATIONCHANGE, thread)?.let { locationHooks[thread] = it }
        }
    }

    fun isUncovered(): Boolean {
        threads.clear()
        windows.clear()
        watch(target)
        val uncovered = visibleRegion()
        locationHooks.entries.removeIf { (thread, handle) ->
            thread !in threads && user.UnhookWinEvent(handle)
        }
        return uncovered
    }

    private fun visibleRegion(): Boolean {
        if (!present(target) || desktop?.isCurrent(target) == false) return false
        val frame = frameBounds(target) ?: return false
        val remaining = Area()
        user.EnumDisplayMonitors(null, null, { _, _, monitor, _ ->
            val part = frame.intersection(monitor.toRectangle())
            if (!part.isEmpty) remaining.add(Area(part))
            1
        }, null)
        if (remaining.isEmpty) return false

        // As in Chromium's native occlusion tracker, subtract opaque windows from front to back.
        user.EnumWindows({ window, _ ->
            if (window == target) return@EnumWindows false
            if (present(window) && opaque(window)) {
                watch(window)
                val cover = opaqueBounds(window)
                if (cover != null && remaining.intersects(cover)) remaining.subtract(Area(cover))
            }
            !remaining.isEmpty
        }, null)
        return !remaining.isEmpty
    }

    private fun present(window: HWND): Boolean =
        user.IsWindowVisible(window) &&
            user.GetWindowLong(window, WinUser.GWL_STYLE) and WinUser.WS_MINIMIZE == 0 &&
            (dwm.DwmGetWindowAttribute(window, DWMWA_CLOAKED, cloaked, Int.SIZE_BYTES) != 0 || cloaked.value == 0)

    private fun frameBounds(window: HWND): Rectangle? {
        // GetWindowRect can include invisible resize borders.
        if (dwm.DwmGetWindowAttribute(window, DWMWA_EXTENDED_FRAME_BOUNDS, bounds, bounds.size()) != 0 &&
            !user.GetWindowRect(window, bounds)
        ) {
            return null
        }
        return bounds.toRectangle().takeUnless { it.isEmpty }
    }

    private fun opaque(window: HWND): Boolean {
        val style = user.GetWindowLong(window, WinUser.GWL_EXSTYLE)
        if (style and WinUser.WS_EX_TRANSPARENT != 0) return false
        if (style and WinUser.WS_EX_LAYERED != 0) {
            // Per-pixel alpha is unknown when UpdateLayeredWindow supplied the pixels.
            if (!user.GetLayeredWindowAttributes(window, null, alpha, flags)) return false
            if (flags.value and WinUser.LWA_COLORKEY != 0) return false
            if (flags.value and WinUser.LWA_ALPHA != 0 && alpha.value.toInt() and 0xff != 255) return false
        }
        return true
    }

    private fun opaqueBounds(window: HWND): Rectangle? {
        val frame = frameBounds(window) ?: return null
        return when (regions.GetWindowRgnBox(window, region)) {
            WinGDI.COMPLEXREGION, WinGDI.NULLREGION -> {
                null
            }

            WinGDI.SIMPLEREGION -> {
                if (!user.GetWindowRect(window, bounds)) return null
                val crop = region.toRectangle()
                crop.translate(bounds.left, bounds.top)
                frame.intersection(crop)
            }

            else -> {
                frame
            }
        }
    }
}

private class VirtualDesktopManager(
    pointer: Pointer,
) : Unknown(pointer) {
    fun isCurrent(window: HWND): Boolean? {
        val current = IntByReference()
        // IVirtualDesktopManager::IsWindowOnCurrentVirtualDesktop follows IUnknown's three methods.
        val result = _invokeNativeInt(3, arrayOf(pointer, window, current))
        return if (result >= 0) current.value != 0 else null
    }

    companion object {
        fun create(): VirtualDesktopManager? {
            val result = PointerByReference()
            val status =
                Ole32.INSTANCE.CoCreateInstance(
                    GUID("{AA509086-5CA9-4C25-8F95-589D3C07B48A}"),
                    null,
                    WTypes.CLSCTX_ALL,
                    GUID("{A5CD92FF-29BE-454C-8D04-D82879FB3F1B}"),
                    result,
                )
            return if (status.toInt() >= 0) VirtualDesktopManager(result.value) else null
        }
    }
}
