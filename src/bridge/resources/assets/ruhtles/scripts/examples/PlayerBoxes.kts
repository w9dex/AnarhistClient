// Example: boxes around players, friends in their own colour, plus a counter on the HUD.
module("PlayerBoxes", "Boxes around players", Category.RENDER) {
    val range = number("Range", 64.0, 8.0, 256.0, 8.0)
    val color = color("Color", 0x66FF5555)
    val friendColor = color("Friend Color", 0x6655FF77)
    val hud = bool("Counter", true)

    var seen = 0

    onRender3D { world ->
        seen = 0
        for (entity in level.entitiesForRendering()) {
            if (entity !is Player || entity === player || player.distanceTo(entity) > range.float) continue
            seen++
            val c = if (isFriend(entity)) friendColor.color else color.color
            world.box(entity.boundingBox.inflate(0.05), c)
        }
    }

    onRender2D { r ->
        if (hud()) r.label("Players: $seen", 6f, 40f, 10f, accent)
    }
}
