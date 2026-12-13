package com.music.bitchord.data

/**
 * The parts of [AppUpdateChecker] that only read a release and compare
 * numbers: which APK asset fits this device, and whether a release is newer
 * than the running build. Kept free of Android so the unit tests can pin them.
 */
internal object UpdateRelease {

    /**
     * The marker CI writes into each release body (as an HTML comment, so
     * GitHub does not render it): the build's Android `versionCode`.
     *
     *     <!-- nevera-version-code: 442 -->
     *
     * The versionCode is what Android itself compares when installing over an
     * existing app, and unlike the display name it only ever goes up. The
     * display name was reset from 4.4.0 to 0.1 for the overhaul, which a
     * name-only comparison reads as a downgrade.
     */
    private val VERSION_CODE_MARKER =
        Regex("""<!--\s*nevera-version-code:\s*(\d+)\s*-->""", RegexOption.IGNORE_CASE)

    /** The release's versionCode, or null for an older release that carries no marker. */
    fun versionCodeFromNotes(notes: String?): Int? =
        notes?.let { VERSION_CODE_MARKER.find(it) }?.groupValues?.get(1)?.toIntOrNull()

    /** The release notes with the marker taken out, for display. */
    fun stripMarker(notes: String?): String? =
        notes?.replace(VERSION_CODE_MARKER, "")?.trim()?.ifEmpty { null }

    /**
     * Whether the release is newer than the running build. With a versionCode
     * on both sides that alone decides it; otherwise the names are compared.
     */
    fun isNewer(
        latestName: String,
        currentName: String,
        latestCode: Int?,
        currentCode: Int,
    ): Boolean =
        if (latestCode != null) latestCode > currentCode else isNewerName(latestName, currentName)

    /** A version split into its numeric dotted parts and whether it carries a "-suffix" (e.g. "-beta2"). */
    private data class ParsedVersion(val parts: List<Int>, val isPreRelease: Boolean)

    private fun parseVersion(raw: String): ParsedVersion {
        val dash = raw.indexOf('-')
        val base = if (dash >= 0) raw.substring(0, dash) else raw
        return ParsedVersion(base.split(".").map { it.toIntOrNull() ?: 0 }, dash >= 0)
    }

    /**
     * Numeric, dot-separated comparison — "1.10" outranks "1.9" — with one
     * extra rule: a "-betaN" build (see the debug build type's
     * `versionNameSuffix` in app/build.gradle.kts) is treated as older than a
     * plain release of the same numbers, since the beta by definition predates
     * the tag it was testing toward. Without this, a beta and the release it
     * matches compare equal and testers never get nudged onto the real build.
     */
    fun isNewerName(latest: String, current: String): Boolean {
        val l = parseVersion(latest)
        val c = parseVersion(current)
        for (i in 0 until maxOf(l.parts.size, c.parts.size)) {
            val a = l.parts.getOrElse(i) { 0 }
            val b = c.parts.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return c.isPreRelease && !l.isPreRelease
    }

    /**
     * The names an ABI's APK may carry at the end of its file name: Gradle's
     * own split name ("_arm64-v8a") and the short one the release workflow
     * uses ("-arm64").
     */
    private val ABI_TOKENS: Map<String, List<String>> = mapOf(
        "arm64-v8a" to listOf("arm64-v8a", "arm64"),
        "armeabi-v7a" to listOf("armeabi-v7a", "armv7", "arm32"),
        "x86_64" to listOf("x86_64"),
        "x86" to listOf("x86"),
    )

    private val UNIVERSAL_TOKENS = listOf("universal")

    private fun endsWithToken(name: String, token: String): Boolean =
        name.endsWith("-$token", ignoreCase = true) || name.endsWith("_$token", ignoreCase = true)

    /**
     * Picks this app's APK for a device from a release's assets, given as
     * (file name, download URL) pairs.
     *
     * An APK built for one of [supportedAbis] wins, in the device's own order
     * (its primary ABI first), as it is the smallest download that installs.
     * Failing that, the universal APK: one named "-universal", or one with no
     * ABI in its name at all. An APK for an ABI the device does not run is
     * never picked, since the installer would refuse it.
     */
    fun pickApk(
        assets: List<Pair<String, String>>,
        prefix: String,
        supportedAbis: List<String>,
    ): String? {
        val apks = assets
            .filter { (name, _) ->
                name.startsWith(prefix, ignoreCase = true) && name.endsWith(".apk", ignoreCase = true)
            }
            .map { (name, url) -> name.dropLast(".apk".length) to url }

        for (abi in supportedAbis) {
            val tokens = ABI_TOKENS[abi] ?: listOf(abi)
            apks.firstOrNull { (name, _) -> tokens.any { endsWithToken(name, it) } }
                ?.let { return it.second }
        }

        val allAbiTokens = ABI_TOKENS.values.flatten()
        return apks.firstOrNull { (name, _) -> UNIVERSAL_TOKENS.any { endsWithToken(name, it) } }?.second
            ?: apks.firstOrNull { (name, _) -> allAbiTokens.none { endsWithToken(name, it) } }?.second
    }
}
