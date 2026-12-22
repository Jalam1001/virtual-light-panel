package io.github.jalam1001.vlp.core

/** The six lighting modes, with the same ids, codes and text as the web app. */
data class LightMode(val id: Int, val code: String, val name: String, val description: String, val experimentalText: String?) {
    val experimental: Boolean get() = experimentalText != null
}

object Modes {
    val ALL = listOf(
        LightMode(1, "L.01", "Daylight",
            "White light at an adjustable apparent colour temperature, for supplemental daytime light and circadian research. \"Apparent\" because the screen mixes three primaries: the colour matches, the spectrum is not daylight's and has not been measured.", null),
        LightMode(2, "L.02", "Blue-enriched",
            "Blue and cyan light for daytime alertness and circadian research. Each RGB channel is adjustable, including mixed whites.", null),
        LightMode(3, "L.03", "Sunrise",
            "A gradual rise from darkness through warm colours to white. Set the rise time, start and final intensity, final colour temperature and profile.", null),
        LightMode(4, "L.04", "Evening amber",
            "Warm, low-blue light for evenings. The blue channel is held at zero and green is capped so the colour stays amber.", null),
        LightMode(5, "L.05", "Green",
            "Green light for experimental investigation of published green-light studies, including migraine and pain research.",
            "This is not a validated treatment. Use it only to investigate the published research."),
        LightMode(6, "L.06", "Red",
            "Red light for investigating whether a consumer display can contribute anything to superficial photobiomodulation.",
            "This is not equivalent to dedicated red-light therapy equipment; no optical measurement or biological evidence supports that yet. It is not an eye treatment: do not use it as a retinal red-light protocol."),
    )

    fun byId(id: Int): LightMode = ALL.firstOrNull { it.id == id } ?: ALL[0]

    val PROFILES = listOf(
        "Linear: steady rise",
        "Smooth: slow start and finish",
        "Gentle: very slow start, like dawn",
    )
}

/** Measurement targets (core/src/measure.rs). */
data class MeasureTarget(val id: Int, val key: String, val name: String)

object MeasureTargets {
    val ALL = listOf(
        MeasureTarget(1, "red", "Red"),
        MeasureTarget(2, "green", "Green"),
        MeasureTarget(3, "blue", "Blue"),
        MeasureTarget(4, "white", "White"),
        MeasureTarget(5, "cyan", "Cyan"),
        MeasureTarget(6, "amber", "Amber"),
        MeasureTarget(7, "custom", "Custom RGB"),
    )
    const val CUSTOM = 7
    fun byId(id: Int): MeasureTarget = ALL.firstOrNull { it.id == id } ?: ALL[0]
}

fun hex(packed: Int): String = "#%06X".format(packed and 0xFFFFFF)
fun unpack(packed: Int): IntArray = intArrayOf((packed shr 16) and 255, (packed shr 8) and 255, packed and 255)
