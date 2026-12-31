package com.mi.oruviax.launcher.motion

import android.os.Handler
import android.os.Looper
import android.view.SurfaceControl
import com.mi.oruviax.launcher.tryLauncherAction
import java.util.WeakHashMap

internal sealed class SurfaceDeform {
    class Bezier(val params: FloatArray) : SurfaceDeform()
    class Projective(val matrix: FloatArray) : SurfaceDeform()
}

/** Tracks every surface modified beyond the launcher's native affine transform and guards
 * deferred transactions so retired or interrupted transitions can never leave a layer tilted. */
internal class SurfaceLedger(private val api: SurfaceApi) {
    private val identityMatrix = FloatArray(16) { if (it % 5 == 0) 1f else 0f }

    private class Entry(
        val surface: SurfaceControl,
        var generation: Long,
        var alpha: Float?,
        var warped: Boolean = false,
        var projected: Boolean = false,
        var retired: Boolean = false,
    )

    private class PendingWrite(
        val surface: SurfaceControl,
        val generation: Long,
        val warped: Boolean,
        val projected: Boolean,
    )

    private val layers = ArrayList<Entry>(6)
    private val pending = WeakHashMap<Tx, MutableList<PendingWrite>>()
    private val main = Handler(Looper.getMainLooper())
    @Volatile var occupied = false
        private set

    private fun entry(surface: SurfaceControl) = layers.firstOrNull { api.same(it.surface, surface) }

    private fun updateOccupied() {
        occupied = layers.isNotEmpty() || pending.isNotEmpty()
    }

    private fun remove(entry: Entry) {
        layers.remove(entry)
        updateOccupied()
    }

    private fun clearDeform(tx: Tx, surface: SurfaceControl, warped: Boolean, projected: Boolean) {
        if (!surface.isValid) return
        if (warped) api.writeWarp(tx, surface, false, SurfaceGeometry.IDENTITY_WARP)
        if (projected) api.writePerspective(tx, surface, identityMatrix)
    }

    private fun restore(tx: Tx, entry: Entry) {
        if (!entry.surface.isValid) return
        entry.alpha?.let { tx.setAlpha(entry.surface, it) }
        clearDeform(tx, entry.surface, entry.warped, entry.projected)
    }

    private fun recordPending(tx: Tx, surface: SurfaceControl, generation: Long, warped: Boolean, projected: Boolean) {
        val list = pending.getOrPut(tx) { ArrayList(2) }
        list.removeAll { api.same(it.surface, surface) }
        list.add(PendingWrite(surface, generation, warped, projected))
        updateOccupied()
    }

    private fun clearPending(tx: Tx, surface: SurfaceControl) {
        val list = pending[tx] ?: return
        list.removeAll { api.same(it.surface, surface) }
        if (list.isEmpty()) pending.remove(tx)
        updateOccupied()
    }

    fun permits(surface: SurfaceControl, generation: Long): Boolean {
        if (!surface.isValid) return false
        val current = entry(surface) ?: return true
        return current.generation <= generation || current.retired
    }

    fun apply(
        tx: Tx,
        surface: SurfaceControl,
        generation: Long,
        deform: SurfaceDeform?,
        originalAlpha: Float? = null,
        alpha: Float? = null,
    ) {
        if (!api.supportsDeform || !surface.isValid) return
        val current = entry(surface)
        if (current != null && !current.retired && current.generation > generation) return

        if (deform == null) {
            clearPending(tx, surface)
            if (current != null) {
                if (originalAlpha != null) current.alpha = null
                restore(tx, current)
                remove(current)
            }
            return
        }

        val useWarp = deform is SurfaceDeform.Bezier
        val useMatrix = deform is SurfaceDeform.Projective
        // If the layer previously used the other deformation path, reset it on the same transaction.
        if (current != null) {
            if (current.warped && !useWarp) api.writeWarp(tx, surface, false, SurfaceGeometry.IDENTITY_WARP)
            if (current.projected && !useMatrix) api.writePerspective(tx, surface, identityMatrix)
        }
        when (deform) {
            is SurfaceDeform.Bezier -> api.writeWarp(tx, surface, true, deform.params)
            is SurfaceDeform.Projective -> api.writePerspective(tx, surface, deform.matrix)
        }
        recordPending(tx, surface, generation, useWarp, useMatrix)

        if (current != null && current.surface === surface) {
            current.generation = generation
            current.alpha = originalAlpha
            current.warped = useWarp
            current.projected = useMatrix
            current.retired = false
        } else {
            if (current != null) remove(current)
            layers.add(Entry(surface, generation, originalAlpha, useWarp, useMatrix, false))
            updateOccupied()
        }
        if (alpha != null) tx.setAlpha(surface, alpha)
    }

    /** Neutralize a deferred transaction right before it merges or applies if its route already ended. */
    fun sanitize(tx: Tx) {
        val writes = pending.remove(tx) ?: return
        for (write in writes) {
            val current = entry(write.surface)
            val stale = current == null || current.retired || current.generation != write.generation
            if (stale) clearDeform(tx, write.surface, write.warped, write.projected)
        }
        updateOccupied()
    }

    fun clearIfOwned(tx: Tx, surface: SurfaceControl, generation: Long) {
        clearPending(tx, surface)
        val current = entry(surface) ?: return
        if (current.generation > generation && !current.retired) return
        restore(tx, current)
        remove(current)
    }

    fun nativeAlpha(surface: SurfaceControl) {
        entry(surface)?.alpha = null
    }

    fun nativeMatrix(tx: Tx, surface: SurfaceControl) {
        clearPending(tx, surface)
        val entry = entry(surface) ?: return
        restore(tx, entry)
        remove(entry)
    }

    /** Mark a generation retired immediately so queued transactions are stripped on commit,
     * then reset now and sweep again after RenderThread frames settle. */
    fun retire(generation: Long, finalDelayMs: Long = 220L) {
        val affected = ArrayList<Entry>(2)
        for (item in layers) {
            if (item.generation == generation) {
                item.retired = true
                affected.add(item)
            }
        }
        if (affected.isEmpty()) return
        flushEntries(affected, removeAfter = false)
        schedule(80L) { sweepRetired(generation, removeAfter = false) }
        schedule(finalDelayMs) { sweepRetired(generation, removeAfter = true) }
    }

    fun release(generation: Long?) {
        if (layers.isEmpty()) return
        if (generation == null) {
            pending.clear()
            flushEntries(ArrayList(layers), removeAfter = true)
            return
        }
        val targets = layers.filter { it.generation == generation }
        if (targets.isEmpty()) return
        flushEntries(targets, removeAfter = true)
    }

    /** Sweep any retired entries left behind when the launcher becomes idle. */
    fun sweepIdle(activeGenerations: Set<Long>) {
        val stale = layers.filter { it.retired || it.generation !in activeGenerations }
        if (stale.isEmpty()) return
        flushEntries(stale, removeAfter = true)
    }

    private fun sweepRetired(generation: Long, removeAfter: Boolean) {
        val targets = layers.filter { it.retired && it.generation == generation }
        if (targets.isEmpty()) return
        flushEntries(targets, removeAfter)
    }

    private fun flushEntries(targets: List<Entry>, removeAfter: Boolean) {
        var dirty = false
        Tx().use { tx ->
            for (item in targets) {
                if (item.surface.isValid) {
                    tryLauncherAction("restore animation surface") {
                        restore(tx, item)
                        dirty = true
                    }
                }
                if (removeAfter || !item.surface.isValid) layers.remove(item)
            }
            updateOccupied()
            if (dirty) tx.apply()
        }
    }

    fun schedule(delay: Long, callback: () -> Unit) {
        if (delay <= 0L) main.post { tryLauncherAction("run surface cleanup", callback) }
        else main.postDelayed({ tryLauncherAction("run delayed surface cleanup", callback) }, delay)
    }
}
