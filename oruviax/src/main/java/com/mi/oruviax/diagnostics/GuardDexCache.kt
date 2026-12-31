package com.mi.oruviax.diagnostics

import android.app.Application
import android.os.Build
import android.util.AtomicFile
import com.mi.oruviax.BuildConfig
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** Stores descriptions only. Each session resolves every member against its own live DexKit bridge. */
internal class GuardDexIndex(private val identity: String) {
    private val rows = linkedMapOf<String, List<String>>()
    var changed = false
        private set

    fun <T : Any> resolve(key: String, lookup: (String) -> T?): List<T>? {
        val descriptors = rows[key] ?: return null
        val restored = runCatching {
            descriptors.map { checkNotNull(lookup(it)) }
        }.getOrNull()
        if (restored == null) {
            rows.remove(key)
            changed = true
        }
        return restored
    }

    fun remember(key: String, descriptors: List<String>) {
        if (key.isBlank() || key.length > MAX_TEXT || descriptors.size !in 1..MAX_METHODS ||
            descriptors.any { it.isBlank() || it.length > MAX_TEXT }) return
        if (rows.size >= MAX_QUERIES && key !in rows) rows.remove(rows.keys.first())
        rows[key] = descriptors
        changed = true
    }

    fun write(output: DataOutputStream) {
        output.writeUTF(identity)
        output.writeInt(rows.size)
        rows.forEach { (key, methods) ->
            output.writeUTF(key)
            output.writeInt(methods.size)
            methods.forEach(output::writeUTF)
        }
    }

    companion object {
        private const val MAX_QUERIES = 128
        private const val MAX_METHODS = 64
        private const val MAX_TEXT = 2048
        fun read(input: DataInputStream, identity: String): GuardDexIndex {
            val index = GuardDexIndex(identity)
            if (input.readUTF() != identity) return index
            val size = input.readInt()
            require(size in 0..MAX_QUERIES)
            repeat(size) {
                val key = input.readUTF()
                val count = input.readInt()
                require(count in 1..MAX_METHODS && key !in index.rows)
                index.remember(key, List(count) { input.readUTF() })
            }
            index.changed = false
            return index
        }
    }
}

/** All cache I/O is optional. A miss or invalidation always falls through to normal discovery. */
internal class GuardDexCache private constructor(
    val generation: Int,
    val index: GuardDexIndex,
    private val file: AtomicFile?,
) {
    fun save() {
        val target = file ?: return
        if (!index.changed || generation != DiagnosticData.cacheGeneration) return
        runCatching { target.writeAtomically(index::write) }
            .onFailure { DiagnosticData.failure("DexKit cache write", it) }
    }

    companion object {
        fun open(apk: String): GuardDexCache {
            val generation = DiagnosticData.cacheGeneration
            return runCatching {
                val directory = checkNotNull(Guard.cacheDirectory(apk))
                val source = File(apk)
                check(source.isFile && source.length() > 0)
                val process = Application.getProcessName().replace(Regex("[^A-Za-z0-9_.-]"), "_")
                val file = AtomicFile(File(directory, "$process.bin"))
                val identity = listOf("anchors-v1", BuildConfig.APP_BUILD_TIMESTAMP, Build.FINGERPRINT,
                    apk, source.length(), source.lastModified(), generation).joinToString("\n")
                val index = runCatching {
                    check(file.baseFile.length() <= 512 * 1024)
                    DataInputStream(file.openRead().buffered()).use { GuardDexIndex.read(it, identity) }
                }.getOrElse { GuardDexIndex(identity) }
                GuardDexCache(generation, index, file)
            }.getOrElse { GuardDexCache(generation, GuardDexIndex("memory"), null) }
        }
    }
}
