package ir.mehran.pakyar

internal enum class Attempt { ACCEPTED, SKIP, PROTECTED, STOP }

// Inputs must come from DeletionPlan.resolveBatches. Never expand a selection by path.
internal suspend fun runDeletion(
    selected: Sequence<CleanFile>,
    active: () -> Unit,
    unchanged: (CleanFile) -> Boolean,
    direct: suspend (CleanFile) -> Attempt,
    request: suspend (List<CleanFile>) -> Boolean,
    absent: (CleanFile) -> Boolean
): Set<String> {
    val removed = mutableSetOf<String>()
    val pending = ArrayList<CleanFile>()
    var cost = 0
    fun verify(file: CleanFile) {
        active()
        if (absent(file)) removed.add(file.key)
    }
    suspend fun flush(): Boolean {
        val batch = pending.filter { active(); unchanged(it) }
        pending.clear()
        cost = 0
        if (batch.isEmpty()) return true
        active()
        if (!request(batch)) return false
        batch.forEach(::verify)
        return true
    }
    for (file in selected) {
        active()
        if (!file.deletable || !unchanged(file)) continue
        active()
        when (direct(file)) {
            Attempt.STOP -> return removed
            Attempt.SKIP -> continue
            Attempt.ACCEPTED -> verify(file)
            Attempt.PROTECTED -> {
                // Conservative UTF-16 parcel estimate including ClipData item overhead.
                if (file.saf || file.uri.length > 4096) continue
                val bytes = 256 + 2 * file.uri.length
                if (cost + bytes > 512 * 1024 && !flush()) return removed
                pending.add(file)
                cost += bytes
                if (pending.size == 1000 && !flush()) return removed
            }
        }
    }
    flush()
    return removed
}
