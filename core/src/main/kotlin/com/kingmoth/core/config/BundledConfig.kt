package com.kingmoth.core.config

/**
 * Reads the config files bundled in the `core` artifact under `/config/`. The Android app and the server both
 * call this at startup and must stop with [ConfigLoadResult.Failed] errors shown when loading fails.
 */
public object BundledConfig {
    private const val DIRECTORY = "/config/"

    /** Reads one bundled file, or returns null when it is not on the classpath. */
    public fun readFile(name: String): String? =
        BundledConfig::class.java
            .getResourceAsStream(DIRECTORY + name)
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { it.readText() }

    /** Loads and validates every bundled config file. */
    public fun load(): ConfigLoadResult = ConfigLoader.load(::readFile)
}
