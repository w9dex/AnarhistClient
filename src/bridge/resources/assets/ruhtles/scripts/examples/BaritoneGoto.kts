// Example: walks to coordinates with Baritone, turns itself off on arrival.
module("BaritoneGoto", "Walks to the target with Baritone", Category.PLAYER) {
    val target = text("Target", "0 64 0", "x y z, or x z")
    val notifyOnArrival = bool("Notify", true)

    var started = 0L

    onEnable {
        val parts = target().trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
        val ok = when (parts.size) {
            3 -> baritoneGoto(parts[0], parts[1], parts[2])
            2 -> baritoneGoto(parts[0], parts[1])
            else -> { error("Target must be 'x y z' or 'x z'"); false }
        }
        if (!ok) {
            if (baritone == null) error("Baritone is not available")
            disableSelf()
            return@onEnable
        }
        started = System.currentTimeMillis()
        info("Going to ${target()}")
    }

    every(1000) {
        // give Baritone a moment to start pathing before checking whether it is done
        if (System.currentTimeMillis() - started > 3000 && !baritoneActive) {
            if (notifyOnArrival()) notify("BaritoneGoto", "Arrived at ${target()}")
            disableSelf()
        }
    }

    onDisable { baritoneStop() }
}
