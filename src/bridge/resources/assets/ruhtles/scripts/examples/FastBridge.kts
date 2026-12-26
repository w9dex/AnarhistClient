// Example: the FastBridge from the docs. Sneaks at the block edge while you bridge backwards and places quickly.
module("FastBridge", "Sneaks at the edge and places blocks fast", Category.PLAYER) {
    val delay = number("Delay", 2, 0, 10, 1, "Ticks between placements")
    val swing = bool("Swing", true)
    val mode = mode("Mode", "Fast", "Fast", "Legit")

    var cooldown = 0

    onEnable { chat("FastBridge on (${mode()})") }
    onDisable { mc.options.keyShift.setDown(false) }

    onTick {
        val below = BlockPos.containing(player.x, player.y - 0.5, player.z)
        val air = level.getBlockState(below).isAir
        if (mode() == "Legit") mc.options.keyShift.setDown(air && player.onGround())
        if (cooldown > 0) { cooldown--; return@onTick }
        if (air && player.mainHandItem.item is net.minecraft.world.item.BlockItem) {
            mc.options.keyUse.setDown(true)
            after(60) { mc.options.keyUse.setDown(false) }
            if (swing()) player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, player.mainHandItem.attackAnimation, false)
            cooldown = delay.int
        }
    }
}
