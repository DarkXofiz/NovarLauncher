package com.mio.util

import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import com.tungsten.fclcore.util.Logging
import java.io.File
import java.util.Locale
import java.util.logging.Level

/**
 * Otomatik FPS Boost (ayar yok, elle açma yok).
 *
 * Mali GPU'lu telefonlarda (Mali-G57, G52, G76, G68 vb.) oyun başlarken otomatik uygulanır:
 *  - Oyun çözünürlüğü üst sınırı ([MALI_MAX_WINDOW_SCALE])
 *  - options.txt içindeki ağır görsel ayarlar yalnızca AŞAĞI çekilir, hiçbir zaman yükseltilmez
 *
 * Mali olmayan cihazlarda hiçbir şey değiştirmez.
 */
object FpsBoost {

    /** Mali cihazlarda oyun çözünürlük çarpanı üst sınırı. */
    const val MALI_MAX_WINDOW_SCALE = 0.75

    private const val PREFS = "launcher"
    private const val KEY_GL_RENDERER = "fps_boost_gl_renderer"

    @Volatile
    private var cachedRenderer: String? = null

    /** Cihazın GPU adını döndürür (ör. "Mali-G57 MC2"). Sonuç kalıcı olarak önbelleğe alınır. */
    fun getGpuRenderer(context: Context): String {
        cachedRenderer?.let { return it }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_GL_RENDERER, null)
        if (!saved.isNullOrEmpty()) {
            cachedRenderer = saved
            return saved
        }
        val queried = queryGlRenderer().orEmpty()
        if (queried.isNotEmpty()) {
            prefs.edit().putString(KEY_GL_RENDERER, queried).apply()
        }
        cachedRenderer = queried
        return queried
    }

    /** Bu cihazda FPS Boost uygulanmalı mı? */
    fun isBoostActive(context: Context): Boolean {
        val renderer = getGpuRenderer(context).lowercase(Locale.ROOT)
        if (renderer.isNotEmpty()) {
            return renderer.contains("mali")
        }
        // EGL sorgusu başarısız olduysa SoC adından tahmin et (MediaTek / Exynos / Kirin = Mali)
        val soc = (Build.HARDWARE + " " + Build.BOARD).lowercase(Locale.ROOT)
        return soc.startsWith("mt") || soc.contains("exynos") || soc.contains("kirin")
    }

    /** Verilen çözünürlük çarpanını Mali sınırına çeker. Daha düşükse dokunmaz. */
    fun capWindowScale(scale: Double): Double {
        return if (scale > MALI_MAX_WINDOW_SCALE) MALI_MAX_WINDOW_SCALE else scale
    }

    /**
     * options.txt dosyasındaki ağır ayarları düşürür. Sadece dosyada zaten var olan anahtarlar
     * değiştirilir ve değerler yalnızca azaltılır. Dosya yoksa hiçbir şey yapılmaz.
     */
    fun tuneGameOptions(gameDir: File) {
        try {
            val file = File(gameDir, "options.txt")
            if (!file.isFile) return
            val original = file.readText()
            val lineBreak = if (original.contains("\r\n")) "\r\n" else "\n"
            val lines = original.split(Regex("\r?\n")).toMutableList()
            var changed = false

            for (i in lines.indices) {
                val line = lines[i]
                val sep = line.indexOf(':')
                if (sep <= 0) continue
                val key = line.substring(0, sep)
                val value = line.substring(sep + 1).trim()
                val newValue = boostedValue(key, value) ?: continue
                if (newValue != value) {
                    lines[i] = "$key:$newValue"
                    changed = true
                }
            }

            if (changed) {
                file.writeText(lines.joinToString(lineBreak))
                Logging.LOG.log(Level.INFO, "FpsBoost: options.txt tuned for Mali GPU")
            }
        } catch (t: Throwable) {
            Logging.LOG.log(Level.WARNING, "FpsBoost: failed to tune options.txt", t)
        }
    }

    /** Yeni değer; anahtar ilgili değilse veya mevcut değer zaten yeterince düşükse null/aynı değer. */
    private fun boostedValue(key: String, value: String): String? {
        return when (key) {
            "renderDistance" -> clampInt(value, 8)
            "simulationDistance" -> clampInt(value, 6)
            "biomeBlendRadius" -> clampInt(value, 1)
            "mipmapLevels" -> clampInt(value, 2)
            "particles" -> raiseInt(value, 1) // 0 = hepsi, 1 = azaltılmış, 2 = minimum
            "graphicsMode" -> if (value.toIntOrNull() != null) clampInt(value, 0) else null
            "entityDistanceScaling" -> clampFloat(value, 0.75f)
            "entityShadows", "fancyGraphics", "fabulousGraphics" -> if (value == "true") "false" else value
            "renderClouds" -> when (value) {
                "true" -> "false"
                "\"true\"", "\"fancy\"" -> "\"false\""
                else -> value
            }
            "clouds" -> if (value == "true") "false" else value
            else -> null
        }
    }

    private fun clampInt(value: String, max: Int): String? {
        val v = value.toIntOrNull() ?: return null
        return if (v > max) max.toString() else value
    }

    private fun raiseInt(value: String, min: Int): String? {
        val v = value.toIntOrNull() ?: return null
        return if (v < min) min.toString() else value
    }

    private fun clampFloat(value: String, max: Float): String? {
        val v = value.toFloatOrNull() ?: return null
        return if (v > max) max.toString() else value
    }

    /** Geçici bir EGL bağlamı açıp GL_RENDERER bilgisini okur. Başarısız olursa null. */
    private fun queryGlRenderer(): String? {
        var display = EGL14.EGL_NO_DISPLAY
        var eglContext = EGL14.EGL_NO_CONTEXT
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return null
            if (!EGL14.eglInitialize(display, null, 0, null, 0)) return null

            val configAttributes = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            if (!EGL14.eglChooseConfig(display, configAttributes, 0, configs, 0, 1, numConfigs, 0)
                || numConfigs[0] == 0
            ) {
                return null
            }

            val contextAttributes = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 2,
                EGL14.EGL_NONE
            )
            eglContext = EGL14.eglCreateContext(
                display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttributes, 0
            )
            if (eglContext == EGL14.EGL_NO_CONTEXT) return null

            if (!EGL14.eglMakeCurrent(
                    display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, eglContext
                )
            ) {
                return null
            }
            return GLES20.glGetString(GLES20.GL_RENDERER)
        } catch (t: Throwable) {
            Logging.LOG.log(Level.WARNING, "FpsBoost: GPU query failed", t)
            return null
        } finally {
            try {
                if (display != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(
                        display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT
                    )
                    if (eglContext != EGL14.EGL_NO_CONTEXT) {
                        EGL14.eglDestroyContext(display, eglContext)
                    }
                    EGL14.eglTerminate(display)
                }
            } catch (_: Throwable) {
            }
        }
    }
}
