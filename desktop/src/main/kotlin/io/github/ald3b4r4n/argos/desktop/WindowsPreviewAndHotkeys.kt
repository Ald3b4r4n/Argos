package io.github.ald3b4r4n.argos.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.GDI32
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinGDI
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import io.github.ald3b4r4n.argos.core.CaptureRegion
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Cursor
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import javax.swing.JDialog
import javax.swing.JPanel
import javax.swing.SwingUtilities
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

@Suppress("FunctionName")
private interface User32Ext : StdCallLibrary {
    fun SetThreadDpiAwarenessContext(ctx: Pointer?): Pointer?
    fun PrintWindow(hwnd: WinDef.HWND, hdcBlt: WinDef.HDC, nFlags: Int): Boolean
    fun GetCursorInfo(info: WinCursorInfo): Boolean
    fun GetIconInfo(hIcon: Pointer, info: WinIconInfo): Boolean
    fun DrawIconEx(
        hdc: WinDef.HDC,
        xLeft: Int,
        yTop: Int,
        hIcon: Pointer,
        cxWidth: Int,
        cyWidth: Int,
        istepIfAniCur: Int,
        hbrFlickerFreeDraw: Pointer?,
        diFlags: Int,
    ): Boolean

    companion object {
        val I: User32Ext = Native.load("user32", User32Ext::class.java, W32APIOptions.DEFAULT_OPTIONS)
    }
}

@Suppress("FunctionName")
private interface Gdi32Ext : StdCallLibrary {
    fun GdiFlush(): Boolean

    companion object {
        val I: Gdi32Ext = Native.load("gdi32", Gdi32Ext::class.java, W32APIOptions.DEFAULT_OPTIONS)
    }
}

@Suppress("PropertyName")
@Structure.FieldOrder("cbSize", "flags", "hCursor", "ptScreenPos")
internal class WinCursorInfo : Structure() {
    @JvmField var cbSize: Int = size()
    @JvmField var flags: Int = 0
    @JvmField var hCursor: Pointer? = null
    @JvmField var ptScreenPos: WinDef.POINT = WinDef.POINT()
}

@Suppress("PropertyName")
@Structure.FieldOrder("fIcon", "xHotspot", "yHotspot", "hbmMask", "hbmColor")
internal class WinIconInfo : Structure() {
    @JvmField var fIcon: Boolean = false
    @JvmField var xHotspot: Int = 0
    @JvmField var yHotspot: Int = 0
    @JvmField var hbmMask: WinDef.HBITMAP? = null
    @JvmField var hbmColor: WinDef.HBITMAP? = null
}

/** Captura rápida de preview ao vivo (Skia) e screenshots PNG para o Estúdio do Argos. */
class LivePreviewGrabber : AutoCloseable {
    private var w = 0
    private var h = 0
    private var memDc: WinDef.HDC? = null
    private var bmp: WinDef.HBITMAP? = null
    private var prev: WinNT.HANDLE? = null
    private var bits: Pointer? = null
    private var raw = ByteArray(0)

    private fun dpiAware() {
        runCatching { User32Ext.I.SetThreadDpiAwarenessContext(Pointer.createConstant(-4L)) }
    }

    private fun ensure(width: Int, height: Int) {
        if (width == w && height == h && memDc != null) return
        close()
        val screen = User32.INSTANCE.GetDC(null)
        try {
            val dc = GDI32.INSTANCE.CreateCompatibleDC(screen)
            val info = WinGDI.BITMAPINFO()
            info.bmiHeader.biWidth = width
            info.bmiHeader.biHeight = -height
            info.bmiHeader.biPlanes = 1
            info.bmiHeader.biBitCount = 32
            info.bmiHeader.biCompression = WinGDI.BI_RGB
            val ptr = PointerByReference()
            val hbmp = GDI32.INSTANCE.CreateDIBSection(dc, info, WinGDI.DIB_RGB_COLORS, ptr, null, 0)
                ?: throw IllegalStateException("CreateDIBSection falhou")
            prev = GDI32.INSTANCE.SelectObject(dc, hbmp)
            memDc = dc
            bmp = hbmp
            bits = ptr.value
            w = width
            h = height
            raw = ByteArray(width * height * 4)
        } finally {
            User32.INSTANCE.ReleaseDC(null, screen)
        }
    }

    private fun drawCursor(dc: WinDef.HDC, originX: Int, originY: Int) {
        val ci = WinCursorInfo()
        if (!User32Ext.I.GetCursorInfo(ci) || (ci.flags and 1) == 0 || ci.hCursor == null) return
        val ii = WinIconInfo()
        var hx = 0
        var hy = 0
        if (User32Ext.I.GetIconInfo(ci.hCursor!!, ii)) {
            hx = ii.xHotspot
            hy = ii.yHotspot
            ii.hbmMask?.let { GDI32.INSTANCE.DeleteObject(it) }
            ii.hbmColor?.let { GDI32.INSTANCE.DeleteObject(it) }
        }
        User32Ext.I.DrawIconEx(dc, ci.ptScreenPos.x - originX - hx, ci.ptScreenPos.y - originY - hy, ci.hCursor!!, 0, 0, 0, null, 0x0003)
    }

    fun grabRect(x: Int, y: Int, width: Int, height: Int, showCursor: Boolean, maxPreviewWidth: Int = 960): ImageBitmap? {
        if (width <= 0 || height <= 0) return null
        dpiAware()
        ensure(width, height)
        val screen = User32.INSTANCE.GetDC(null) ?: return null
        val ok = try {
            GDI32.INSTANCE.BitBlt(memDc, 0, 0, width, height, screen, x, y, 0x00CC0020 or 0x40000000)
        } finally {
            User32.INSTANCE.ReleaseDC(null, screen)
        }
        if (!ok) return null
        if (showCursor) drawCursor(memDc!!, x, y)
        Gdi32Ext.I.GdiFlush()
        bits!!.read(0, raw, 0, raw.size)
        return toPreviewBitmap(raw, width, height, maxPreviewWidth)
    }

    fun grabWindow(hwndValue: Long, showCursor: Boolean, maxPreviewWidth: Int = 960): ImageBitmap? {
        if (hwndValue == 0L) return null
        dpiAware()
        val hwnd = WinDef.HWND(Pointer.createConstant(hwndValue))
        if (!User32.INSTANCE.IsWindow(hwnd)) return null
        val rect = WinDef.RECT()
        if (!User32.INSTANCE.GetWindowRect(hwnd, rect)) return null
        val width = (rect.right - rect.left).coerceAtLeast(16)
        val height = (rect.bottom - rect.top).coerceAtLeast(16)
        ensure(width, height)
        var ok = User32Ext.I.PrintWindow(hwnd, memDc!!, 0x00000002)
        if (!ok) ok = User32Ext.I.PrintWindow(hwnd, memDc!!, 0)
        if (!ok) return grabRect(rect.left, rect.top, width, height, showCursor, maxPreviewWidth)
        if (showCursor) drawCursor(memDc!!, rect.left, rect.top)
        Gdi32Ext.I.GdiFlush()
        bits!!.read(0, raw, 0, raw.size)
        return toPreviewBitmap(raw, width, height, maxPreviewWidth)
    }

    /** Captura screenshot PNG em resolução total (sem redução). */
    fun saveScreenshotPng(targetFile: File, x: Int, y: Int, width: Int, height: Int, showCursor: Boolean, hwndValue: Long? = null): Boolean {
        dpiAware()
        val rawW: Int
        val rawH: Int
        if (hwndValue != null && hwndValue != 0L) {
            val hwnd = WinDef.HWND(Pointer.createConstant(hwndValue))
            if (!User32.INSTANCE.IsWindow(hwnd)) return false
            val rect = WinDef.RECT()
            if (!User32.INSTANCE.GetWindowRect(hwnd, rect)) return false
            rawW = (rect.right - rect.left).coerceAtLeast(16)
            rawH = (rect.bottom - rect.top).coerceAtLeast(16)
            ensure(rawW, rawH)
            if (!User32Ext.I.PrintWindow(hwnd, memDc!!, 0x00000002)) {
                User32Ext.I.PrintWindow(hwnd, memDc!!, 0)
            }
            if (showCursor) drawCursor(memDc!!, rect.left, rect.top)
        } else {
            rawW = width.coerceAtLeast(16)
            rawH = height.coerceAtLeast(16)
            ensure(rawW, rawH)
            val screen = User32.INSTANCE.GetDC(null) ?: return false
            try {
                if (!GDI32.INSTANCE.BitBlt(memDc, 0, 0, rawW, rawH, screen, x, y, 0x00CC0020 or 0x40000000)) return false
            } finally {
                User32.INSTANCE.ReleaseDC(null, screen)
            }
            if (showCursor) drawCursor(memDc!!, x, y)
        }
        Gdi32Ext.I.GdiFlush()
        bits!!.read(0, raw, 0, raw.size)
        val img = Image.makeRaster(ImageInfo(rawW, rawH, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), raw, rawW * 4)
        return try {
            val png = img.encodeToData(EncodedImageFormat.PNG, 100)?.bytes ?: return false
            targetFile.parentFile?.mkdirs()
            targetFile.writeBytes(png)
            true
        } finally {
            img.close()
        }
    }

    private fun toPreviewBitmap(bgra: ByteArray, srcW: Int, srcH: Int, maxW: Int): ImageBitmap {
        val img = Image.makeRaster(ImageInfo(srcW, srcH, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), bgra, srcW * 4)
        try {
            val scale = min(1.0, maxW.toDouble() / srcW.toDouble())
            val dstW = (srcW * scale).roundToInt().coerceAtLeast(1)
            val dstH = (srcH * scale).roundToInt().coerceAtLeast(1)
            if (dstW == srcW && dstH == srcH) return img.toComposeImageBitmap()
            val surface = Surface.makeRaster(ImageInfo(dstW, dstH, ColorType.BGRA_8888, ColorAlphaType.OPAQUE))
            try {
                surface.canvas.drawImageRect(
                    img,
                    Rect.makeWH(srcW.toFloat(), srcH.toFloat()),
                    Rect.makeWH(dstW.toFloat(), dstH.toFloat()),
                    SamplingMode.LINEAR,
                    null,
                    true,
                )
                return surface.makeImageSnapshot().use { it.toComposeImageBitmap() }
            } finally {
                surface.close()
            }
        } finally {
            img.close()
        }
    }

    override fun close() {
        val dc = memDc ?: return
        prev?.let { GDI32.INSTANCE.SelectObject(dc, it) }
        bmp?.let { GDI32.INSTANCE.DeleteObject(it) }
        GDI32.INSTANCE.DeleteDC(dc)
        memDc = null; bmp = null; prev = null; bits = null; w = 0; h = 0
    }
}

/** Atalhos globais do Windows: F9 (Gravar/Parar), F10 (Pausar/Retomar), F11 (Screenshot PNG). */
class GlobalHotkeys(
    private val onToggleRecord: () -> Unit,
    private val onTogglePause: () -> Unit,
    private val onScreenshot: () -> Unit,
) : AutoCloseable {
    @Volatile private var running = false
    private var threadId = 0
    private var worker: Thread? = null

    fun start() {
        if (running) return
        running = true
        worker = thread(name = "argos-hotkeys", isDaemon = true) {
            threadId = com.sun.jna.platform.win32.Kernel32.INSTANCE.GetCurrentThreadId()
            // VK_F9 = 0x78, VK_F10 = 0x79, VK_F11 = 0x7A, MOD_NOREPEAT = 0x4000
            User32.INSTANCE.RegisterHotKey(null, 1, 0x4000, 0x78)
            User32.INSTANCE.RegisterHotKey(null, 2, 0x4000, 0x79)
            User32.INSTANCE.RegisterHotKey(null, 3, 0x4000, 0x7A)
            val msg = WinUser.MSG()
            while (running && User32.INSTANCE.GetMessage(msg, null, 0, 0) > 0) {
                if (msg.message == WinUser.WM_HOTKEY) {
                    when (msg.wParam.toInt()) {
                        1 -> runCatching { onToggleRecord() }
                        2 -> runCatching { onTogglePause() }
                        3 -> runCatching { onScreenshot() }
                    }
                }
            }
            User32.INSTANCE.UnregisterHotKey(null, 1)
            User32.INSTANCE.UnregisterHotKey(null, 2)
            User32.INSTANCE.UnregisterHotKey(null, 3)
        }
    }

    override fun close() {
        running = false
        if (threadId != 0) {
            runCatching { User32.INSTANCE.PostThreadMessage(threadId, WinUser.WM_QUIT, WinDef.WPARAM(0), WinDef.LPARAM(0)) }
        }
    }
}

/** Seletor visual de região em tela cheia (estilo OBS / ShareX). */
object RegionSelectorOverlay {
    fun pickRegion(onSelected: (CaptureRegion?) -> Unit) {
        SwingUtilities.invokeLater {
            val ge = GraphicsEnvironment.getLocalGraphicsEnvironment()
            var union = Rectangle(0, 0, 0, 0)
            for (gd in ge.screenDevices) {
                val b = gd.defaultConfiguration.bounds
                union = if (union.width == 0) Rectangle(b) else union.union(b)
            }
            val scaleX = ge.defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX
            val scaleY = ge.defaultScreenDevice.defaultConfiguration.defaultTransform.scaleY

            val dialog = JDialog().apply {
                isUndecorated = true
                isAlwaysOnTop = true
                background = Color(0, 0, 0, 1)
                bounds = union
                cursor = Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR)
            }

            var startPt: Point? = null
            var curPt: Point? = null

            val panel = object : JPanel() {
                init { isOpaque = false }
                override fun paintComponent(g: Graphics) {
                    val g2 = g as Graphics2D
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    g2.color = Color(8, 12, 24, 125)
                    g2.fillRect(0, 0, width, height)

                    // Dica no topo
                    g2.color = Color(18, 26, 48, 225)
                    g2.fillRoundRect(width / 2 - 220, 24, 440, 40, 20, 20)
                    g2.color = Color(0, 212, 255)
                    g2.stroke = BasicStroke(1.5f)
                    g2.drawRoundRect(width / 2 - 220, 24, 440, 40, 20, 20)
                    g2.font = Font("Segoe UI", Font.BOLD, 14)
                    g2.color = Color.WHITE
                    g2.drawString("Arraste para escolher a região de captura  •  ESC cancela", width / 2 - 195, 49)

                    val s = startPt
                    val c = curPt
                    if (s != null && c != null) {
                        val rx = min(s.x, c.x)
                        val ry = min(s.y, c.y)
                        val rw = abs(c.x - s.x)
                        val rh = abs(c.y - s.y)
                        g2.color = Color(0, 212, 255, 36)
                        g2.fillRect(rx, ry, rw, rh)
                        g2.color = Color(0, 212, 255)
                        g2.stroke = BasicStroke(2.5f)
                        g2.drawRect(rx, ry, rw, rh)

                        val physW = (rw * scaleX).roundToInt()
                        val physH = (rh * scaleY).roundToInt()
                        val label = "${physW} × ${physH} px"
                        g2.color = Color(12, 18, 34, 230)
                        g2.fillRoundRect(rx, maxOf(0, ry - 30), 130, 24, 10, 10)
                        g2.color = Color(0, 212, 255)
                        g2.font = Font("Consolas", Font.BOLD, 12)
                        g2.drawString(label, rx + 10, maxOf(16, ry - 14))
                    }
                }
            }

            panel.addMouseListener(object : MouseAdapter() {
                override fun mousePressed(e: MouseEvent) {
                    startPt = e.point
                    curPt = e.point
                    panel.repaint()
                }
                override fun mouseReleased(e: MouseEvent) {
                    val s = startPt ?: return
                    val rx = min(s.x, e.x)
                    val ry = min(s.y, e.y)
                    val rw = abs(e.x - s.x)
                    val rh = abs(e.y - s.y)
                    dialog.dispose()
                    if (rw >= 32 && rh >= 32) {
                        val region = CaptureRegion(
                            x = ((union.x + rx) * scaleX).roundToInt(),
                            y = ((union.y + ry) * scaleY).roundToInt(),
                            width = (rw * scaleX).roundToInt(),
                            height = (rh * scaleY).roundToInt(),
                        ).normalized()
                        onSelected(region)
                    } else {
                        onSelected(null)
                    }
                }
            })
            panel.addMouseMotionListener(object : MouseMotionAdapter() {
                override fun mouseDragged(e: MouseEvent) {
                    curPt = e.point
                    panel.repaint()
                }
            })
            dialog.addKeyListener(object : KeyAdapter() {
                override fun keyPressed(e: KeyEvent) {
                    if (e.keyCode == KeyEvent.VK_ESCAPE) {
                        dialog.dispose()
                        onSelected(null)
                    }
                }
            })

            dialog.contentPane = panel
            dialog.isVisible = true
            dialog.requestFocus()
        }
    }
}

/** Garante instância única do Argos no Windows e traz a janela existente para frente. */
object SingleInstance {
    private const val PORT = 53741
    private var server: ServerSocket? = null

    fun acquireOrActivateExisting(onActivate: () -> Unit): Boolean {
        return try {
            val s = ServerSocket(PORT, 4, InetAddress.getLoopbackAddress())
            server = s
            thread(name = "argos-single-instance", isDaemon = true) {
                while (!s.isClosed) {
                    runCatching {
                        s.accept().use {
                            SwingUtilities.invokeLater { onActivate() }
                        }
                    }
                }
            }
            true
        } catch (_: Throwable) {
            runCatching { Socket(InetAddress.getLoopbackAddress(), PORT).close() }
            false
        }
    }

    fun release() {
        runCatching { server?.close() }
        server = null
    }
}
