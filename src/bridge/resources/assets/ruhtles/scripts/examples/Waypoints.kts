// Example: waypoints saved in the script's storage, managed with a chat command, drawn over the world.
//   .wp add <name>   .wp remove <name>   .wp list
module("Waypoints", "Saved points with labels over the world", Category.RENDER) {
    val color = color("Color", 0xFF7AA2F7)

    fun names(): List<String> = storage.stringList("names")

    command("wp", "Waypoints: add, remove, list") { args ->
        when (args.getOrNull(0)) {
            "add" -> {
                val name = args.getOrNull(1) ?: return@command error("Usage: .wp add <name>")
                storage["$name.pos"] = "${player.blockX} ${player.blockY} ${player.blockZ}"
                storage["names"] = (names() - name) + name
                success("Waypoint $name saved")
            }
            "remove" -> {
                val name = args.getOrNull(1) ?: return@command error("Usage: .wp remove <name>")
                storage.remove("$name.pos")
                storage["names"] = names() - name
                info("Waypoint $name removed")
            }
            else -> info("Waypoints: " + names().joinToString().ifEmpty { "none" })
        }
    }

    onRender2D { r ->
        for (name in names()) {
            val p = storage.string("$name.pos").split(" ").mapNotNull { it.toIntOrNull() }
            if (p.size != 3) continue
            val at = Vec3(p[0] + 0.5, p[1] + 1.5, p[2] + 0.5)
            r.textAt(at, "$name  ${player.position().distanceTo(at).toInt()}m", color.color)
        }
    }
}
