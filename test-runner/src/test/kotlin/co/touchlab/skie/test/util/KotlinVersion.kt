package co.touchlab.skie.test.util

data class KotlinVersion(
    val value: String,
) {
    fun isAtLeast(major: Int, minor: Int): Boolean {
        val components = value.split(".").map { component -> component.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val actualMajor = components[0]
        val actualMinor = components.getOrElse(1) { 0 }
        return actualMajor > major || actualMajor == major && actualMinor >= minor
    }

    val defaultGradleVersion: String
        get() = if (isAtLeast(2, 5)) "8.14.3" else "8.8"

    override fun toString(): String = value
}
