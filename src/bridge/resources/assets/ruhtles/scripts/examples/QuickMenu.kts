// Example: a small window (.qm) to tweak other modules: toggles, a preset list, an AttackAura range field.
command("qm", "Opens the quick menu") {
    openScreen("Quick menu", 280f) {
        label("Modules")
        for (name in listOf("AttackAura", "AutoSprint", "Speed")) {
            val m = moduleByName(name) ?: continue
            toggle(name, m.isEnabled) { on -> m.setEnabled(on) }
        }
        space(4f)
        label("AttackAura range")
        field("3.0 .. 6.0", moduleByName("AttackAura")?.get("Range")?.toString() ?: "") { text ->
            text.toDoubleOrNull()?.let { moduleByName("AttackAura")?.set("Range", it) }
        }
        val presets = presets("AttackAura")
        if (presets.isNotEmpty()) {
            label("AttackAura presets")
            list(presets, rows = 4) { preset ->
                if (preset("AttackAura", preset)) notify("Quick menu", "Preset $preset applied")
            }
        }
        space(4f)
        button("Close") { close() }
    }
}
