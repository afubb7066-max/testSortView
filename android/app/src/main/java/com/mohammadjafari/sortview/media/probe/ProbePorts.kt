package com.mohammadjafari.sortview.media.probe

import java.io.File

/**
 * Pure-JVM ports owned by `media.probe` so the integrity engine never depends
 * on concrete `data.*` persistence classes (dependency direction: `data -> probe`).
 */
interface IgnoreLookup {
    fun isIgnored(file: File): Boolean
}

/**
 * Persistence boundary for [ProbeCache]. Concrete disk-backed implementations
 * live in `data.integrity` (e.g. `AtomicProbeCacheStorage`), while pure-JVM
 * unit tests can use [InMemoryProbeCacheStorage].
 */
interface ProbeCacheStorage {
    fun load(): Map<String, ProbeResult>
    fun save(entries: Map<String, ProbeResult>)
}

/** Lightweight in-memory [ProbeCacheStorage] for pure-JVM tests or ephemeral sessions. */
class InMemoryProbeCacheStorage : ProbeCacheStorage {
    private var snapshot: Map<String, ProbeResult> = emptyMap()
    override fun load(): Map<String, ProbeResult> = snapshot
    override fun save(entries: Map<String, ProbeResult>) {
        snapshot = LinkedHashMap(entries)
    }
}
