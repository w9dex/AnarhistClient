// Example: keeps a totem in the offhand when health drops below the threshold.
module("AutoTotemLite", "Puts a totem into the offhand at low health", Category.COMBAT) {
    val health = number("Health", 8.0, 1.0, 20.0, 0.5, "Swap at or below this health")
    val always = bool("Always", false, "Keep a totem in the offhand all the time")
    val announce = bool("Announce", true)

    onTick {
        if (inventory.busy || mc.gui.screen() != null) return@onTick
        if (inventory.offhand.`is`(Items.TOTEM_OF_UNDYING)) return@onTick
        if (!always() && player.health > health.float) return@onTick
        val slot = inventory.find(Items.TOTEM_OF_UNDYING)
        if (slot < 0) return@onTick
        inventory.toOffhand(slot)
        if (announce()) notify("AutoTotemLite", "Totem in the offhand, ${inventory.count(Items.TOTEM_OF_UNDYING)} left")
    }
}
