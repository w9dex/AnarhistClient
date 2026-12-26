package dev.scripting.api

import kotlin.script.experimental.annotations.KotlinScript
import kotlin.script.experimental.api.ScriptAcceptedLocation
import kotlin.script.experimental.api.ScriptCompilationConfiguration
import kotlin.script.experimental.api.acceptedLocations
import kotlin.script.experimental.api.compilerOptions
import kotlin.script.experimental.api.defaultImports
import kotlin.script.experimental.api.ide
import kotlin.script.experimental.api.ResultWithDiagnostics
import kotlin.script.experimental.api.ScriptCollectedData
import kotlin.script.experimental.api.ScriptConfigurationRefinementContext
import kotlin.script.experimental.api.asSuccess
import kotlin.script.experimental.api.collectedAnnotations
import kotlin.script.experimental.api.importScripts
import kotlin.script.experimental.api.refineConfiguration
import kotlin.script.experimental.api.makeFailureResult
import kotlin.script.experimental.host.FileScriptSource
import dev.scripting.ScriptManager
import java.io.File

/**
 * The script definition: every `.kts` file in `<gameDir>/ruhtles/scripts` compiles to a subclass of this, so the whole
 * [ScriptApi] (module(), mc, player, chat()...) is in scope at the top level of a script.
 */
@KotlinScript(
    displayName = "Ruhtles script",
    fileExtension = "kts",
    compilationConfiguration = RuhtlesScriptCompilation::class
)
abstract class RuhtlesScript : ScriptApi()

object RuhtlesScriptCompilation : ScriptCompilationConfiguration({
    defaultImports(
        "dev.scripting.api.*",
        "dev.core.module.Category",
        "dev.core.module.Module",
        "dev.core.module.setting.*",
        "dev.ui.hud.Notifications",
        "dev.ui.hud.HudStyle",
        "dev.gfx.canvas.Icon",
        "dev.ui.kit.Theme",
        "dev.gfx.canvas.Renderer2D",
        "dev.gfx.canvas.font.Fonts",
        "dev.gfx.world.World3D",
        "dev.gfx.world.JapanFx",
        "dev.game.rotation.Rotation",
        "dev.game.rotation.RotationUtil",
        "dev.game.entity.Friends",
        "net.minecraft.world.phys.Vec3",
        "net.minecraft.world.phys.AABB",
        "net.minecraft.core.BlockPos",
        "net.minecraft.world.item.Items",
        "net.minecraft.world.item.ItemStack",
        "net.minecraft.world.level.block.Blocks",
        "net.minecraft.world.entity.Entity",
        "net.minecraft.world.entity.LivingEntity",
        "net.minecraft.world.entity.player.Player",
        "net.minecraft.network.protocol.Packet",
        "com.mojang.blaze3d.platform.InputConstants"
    )
    compilerOptions("-jvm-target", "25", "-no-stdlib", "-no-reflect")
    ide {
        acceptedLocations(ScriptAcceptedLocation.Everywhere)
    }
    refineConfiguration {
        onAnnotations(Import::class, handler = ::importScripts)
    }
}) {
    private fun readResolve(): Any = RuhtlesScriptCompilation
}


/** @file:Import("a.kts", ...) — the named files of the scripts folder are compiled in and run before this script. */
private fun importScripts(context: ScriptConfigurationRefinementContext): ResultWithDiagnostics<ScriptCompilationConfiguration> {
    val annotations = context.collectedData?.get(ScriptCollectedData.collectedAnnotations)
    if (annotations.isNullOrEmpty()) return context.compilationConfiguration.asSuccess()
    val root = ScriptManager.get().dir().toFile().canonicalFile
    val sources = ArrayList<FileScriptSource>()
    for (entry in annotations) {
        val import = entry.annotation as? Import ?: continue
        for (path in import.paths) {
            val file = File(root, path).canonicalFile
            if (!file.path.startsWith(root.path)) return makeFailureResult("Import \"$path\" is outside the scripts folder")
            if (!file.isFile) return makeFailureResult("Import \"$path\" not found in ${root.path}")
            sources.add(FileScriptSource(file))
        }
    }
    return ScriptCompilationConfiguration(context.compilationConfiguration) {
        importScripts.append(sources)
    }.asSuccess()
}