// Example: tracers and name tags for players, pauses AttackAura while you hold the key.
module("Tracers", "Lines to players, tags above their heads", Category.RENDER) {
    val range = number("Range", 96.0, 16.0, 256.0, 8.0)
    val color = color("Color", 0xCCFF5555)
    val tags = bool("Tags", true)
    val pauseKey = keybind("Pause aura while held")

    onRender3D { world ->
        for (p in players(range())) world.tracer(p, if (isFriend(p)) 0xCC55FF77.toInt() else color.color)
    }

    onRender2D { r ->
        if (!tags()) return@onRender2D
        for (p in players(range())) r.nameTag(p, "${p.name.string}  ${"%.1f".format(p.health)}♥")
    }

    onTick {
        val aura = moduleByName("AttackAura") ?: return@onTick
        if (pauseKey.isDown()) block(aura, 2)
    }
}
