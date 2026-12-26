// Example: answers in chat when a message contains the trigger word.
module("ChatResponder", "Replies to a trigger word in chat", Category.MISC) {
    val trigger = text("Trigger", "!time")
    val reply = text("Reply", "Server time: %time%")
    val delay = number("Delay", 1000, 0, 5000, 100, "Milliseconds before the reply")
    val cooldown = number("Cooldown", 5, 1, 60, 1, "Seconds between replies")

    var last = 0L

    onChat { message ->
        if (trigger().isBlank() || !message.contains(trigger(), ignoreCase = true)) return@onChat
        if (message.contains(player.name.string) && message.contains(reply().substringBefore('%'))) return@onChat
        val now = System.currentTimeMillis()
        if (now - last < cooldown.int * 1000L) return@onChat
        last = now
        after(delay.double.toLong()) {
            say(reply().replace("%time%", java.time.LocalTime.now().withNano(0).toString()))
        }
    }
}
