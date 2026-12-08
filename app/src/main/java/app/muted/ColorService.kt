package app.muted

import kotlin.math.roundToInt
import kotlin.system.exitProcess

/**
 * Executes inside the Shizuku UserService process, which runs with shell (adb) privileges.
 * Deliberately tiny: it can do exactly one thing, set display saturation.
 * No generic command execution is exposed (keeps the Play review story clean).
 *
 * Methods are tried in order; the winner is cached so later calls spawn one process.
 */
class ColorService() : IColorService.Stub() {

    private enum class Method(val label: String) {
        COLOR_DISPLAY("color_display"),   // cmd color_display set-saturation 0..100
        SURFACEFLINGER("surfaceflinger"), // service call SurfaceFlinger 1022 f 0.0..1.0
    }

    private var working: Method? = null

    override fun destroy() {
        exitProcess(0)
    }

    override fun activeMethod(): String = working?.label ?: ""

    override fun setSaturation(level: Float): String {
        val clamped = level.coerceIn(0f, 1f)

        // Try the cached winner first, then everything else.
        val order = listOfNotNull(working) + Method.values().filter { it != working }
        val errors = mutableListOf<String>()

        for (m in order) {
            val (ok, detail) = attempt(m, clamped)
            if (ok) {
                working = m
                return ""
            }
            errors += "${m.label}: $detail"
        }
        working = null
        return errors.joinToString("\n")
    }

    private fun attempt(m: Method, level: Float): Pair<Boolean, String> = when (m) {
        Method.COLOR_DISPLAY -> {
            val pct = (level * 100).roundToInt().toString()
            val (code, out) = run("cmd", "color_display", "set-saturation", pct)
            val failed = code != 0 ||
                out.contains("Exception", ignoreCase = true) ||
                out.contains("Error", ignoreCase = true) ||
                out.contains("Unknown", ignoreCase = true)
            (!failed) to "exit=$code ${out.ifEmpty { "(no output)" }}"
        }
        Method.SURFACEFLINGER -> {
            val arg = String.format(java.util.Locale.US, "%.3f", level)
            val (code, out) = run("service", "call", "SurfaceFlinger", "1022", "f", arg)
            // NO_ERROR prints as Parcel(00000000 ...). Anything else is a failure.
            out.contains("Parcel(00000000") to "exit=$code ${out.ifEmpty { "(no output)" }}"
        }
    }

    private fun run(vararg cmd: String): Pair<Int, String> = try {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        p.waitFor() to out
    } catch (t: Throwable) {
        -1 to t.toString()
    }
}
