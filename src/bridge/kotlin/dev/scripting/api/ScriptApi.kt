package dev.scripting.api

import baritone.api.BaritoneAPI
import baritone.api.IBaritone
import baritone.api.pathing.goals.GoalBlock
import baritone.api.pathing.goals.GoalXZ
import com.mojang.blaze3d.platform.InputConstants
import dev.boot.Ruhtles
import dev.core.module.Category
import dev.core.module.Module
import dev.core.module.setting.BooleanSetting
import dev.core.module.setting.ColorSetting
import dev.core.module.setting.KeybindSetting
import dev.core.module.setting.ModeSetting
import dev.core.module.setting.NumberSetting
import dev.core.module.setting.Setting
import dev.core.module.setting.TextSetting
import dev.game.ChatUtil
import dev.game.entity.Friends
import dev.game.inventory.InventoryActions
import dev.game.inventory.PlayerInv
import dev.game.rotation.Rotation
import dev.game.rotation.RotationProcess
import dev.game.rotation.RotationUtil
import dev.game.world.BlockAim
import dev.gfx.canvas.Renderer2D
import dev.gfx.canvas.font.Fonts
import dev.gfx.world.JapanFx
import dev.gfx.world.World3D
import dev.scripting.ScriptManager
import dev.scripting.ScriptModule
import dev.ui.hud.Notifications
import dev.gfx.canvas.Icon
import dev.gfx.canvas.font.Font
import dev.ui.kit.Theme
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.Packet
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.slf4j.LoggerFactory

/**
 * Everything a script can reach, both at the top level of a script and inside a `module { }` block.
 * All of it is meant for the game thread (handlers and timers run there; packet handlers may run on the network thread).
 */
open class ScriptContext {
    /** File name of the script (without .kts) this code belongs to. */
    val scriptName: String = ScriptManager.get().loadingScript() ?: "script"

    private val logger by lazy { LoggerFactory.getLogger("ruhtles-script/$scriptName") }

    // ---- game ----

    val mc: Minecraft get() = Minecraft.getInstance()

    /** The local player; throws outside a world. Handlers (onTick, onRender...) only run inside one. */
    val player: LocalPlayer get() = mc.player ?: throw IllegalStateException("not in a world")
    val playerOrNull: LocalPlayer? get() = mc.player
    val level: ClientLevel get() = mc.level ?: throw IllegalStateException("not in a world")
    val levelOrNull: ClientLevel? get() = mc.level
    val inGame: Boolean get() = mc.player != null && mc.level != null

    // ---- output ----

    /** A line in chat with the "script" prefix (only you see it). */
    fun chat(message: Any?) = line(message, ChatFormatting.GRAY, ScriptManager.LogLevel.INFO)
    fun info(message: Any?) = line(message, ChatFormatting.GRAY, ScriptManager.LogLevel.INFO)
    fun success(message: Any?) = line(message, ChatFormatting.GREEN, ScriptManager.LogLevel.SUCCESS)
    fun warn(message: Any?) = line(message, ChatFormatting.YELLOW, ScriptManager.LogLevel.WARN)
    fun error(message: Any?) = line(message, ChatFormatting.RED, ScriptManager.LogLevel.ERROR)

    private fun line(message: Any?, color: ChatFormatting, level: ScriptManager.LogLevel) {
        ScriptManager.get().log(scriptName, level, message.toString())
        ChatUtil.send(ChatUtil.prefix("script").append(Component.literal(message.toString()).withStyle(color)))
    }

    /** Sends a chat message to the server (as if typed). */
    fun say(message: String) {
        playerOrNull?.connection?.sendChat(message)
    }

    /** Sends a command to the server, without the leading slash. */
    fun sendCommand(command: String) {
        playerOrNull?.connection?.sendCommand(command.removePrefix("/"))
    }

    /** A toast in the HUD notifications. */
    fun notify(title: String, message: String = "", kind: Notifications.Kind = Notifications.Kind.INFO) {
        Notifications.push(title, message, kind, null)
    }

    /** Into the game log (logs/latest.log), as ruhtles-script/<name>. */
    fun log(message: Any?) {
        logger.info(message.toString())
        ScriptManager.get().log(scriptName, ScriptManager.LogLevel.INFO, message.toString())
    }

    // ---- rotations ----

    val rotations: RotationProcess get() = RotationProcess.get()

    /** Turns the head through the rotation system (silent for the server side logic, smoothed by speed 0..1+). */
    fun rotate(yaw: Float, pitch: Float, priority: Int = 50, speed: Float = 1f) =
        BlockAim.aimRotation(Rotation(yaw, pitch), priority, speed, speed)

    fun rotate(rotation: Rotation, priority: Int = 50, speed: Float = 1f) =
        BlockAim.aimRotation(rotation, priority, speed, speed)

    fun lookAt(point: Vec3, priority: Int = 50, speed: Float = 1f) = BlockAim.aim(point, priority, speed)
    fun lookAt(entity: Entity, priority: Int = 50, speed: Float = 1f) = rotate(rotationTo(entity), priority, speed)
    fun rotationTo(entity: Entity): Rotation = RotationUtil.toEntity(player, entity)
    fun rotationTo(point: Vec3): Rotation = RotationUtil.toLocation(player.eyePosition, point)
    fun stopRotation() = RotationProcess.get().stopRotation()

    // ---- inventory ----

    val inventory: Inv get() = Inv

    object Inv {
        /** Hotbar slot 0..8 holding the item (the selected slot first), -1 if none. */
        fun findHotbar(item: Item): Int = PlayerInv.findHotbar { it.`is`(item) }
        fun findHotbar(filter: (ItemStack) -> Boolean): Int = PlayerInv.findHotbar { filter(it) }

        /** Inventory index 0..35 (hotbar first), -1 if none. */
        fun find(item: Item): Int = PlayerInv.find { it.`is`(item) }
        fun find(filter: (ItemStack) -> Boolean): Int = PlayerInv.find { filter(it) }
        fun count(item: Item): Int {
            var n = 0
            for (i in 0 until 36) if (PlayerInv.get(i).`is`(item)) n += PlayerInv.get(i).count
            return n
        }

        operator fun get(index: Int): ItemStack = PlayerInv.get(index)
        val selected: Int get() = PlayerInv.inventory().selectedSlot
        fun select(hotbar: Int) = PlayerInv.select(hotbar)
        val mainHand: ItemStack get() = Minecraft.getInstance().player?.mainHandItem ?: ItemStack.EMPTY
        val offhand: ItemStack get() = Minecraft.getInstance().player?.offhandItem ?: ItemStack.EMPTY

        /** Swaps an inventory index (0..35) with a hotbar slot 0..8, or with the offhand when hotbar = 40. */
        fun swap(index: Int, hotbar: Int) {
            InventoryActions.get().enqueue(InventoryActions.Click.swap(InventoryActions.menuSlot(index), hotbar))
        }

        fun toOffhand(index: Int) = swap(index, 40)
        val busy: Boolean get() = InventoryActions.get().busy()
    }

    // ---- other modules ----

    inline fun <reified T : Module> module(): T = Ruhtles.MODULES.get(T::class.java)
    fun moduleByName(name: String): Module? = Ruhtles.MODULES.byName(name)
    fun isEnabled(name: String): Boolean = moduleByName(name)?.isEnabled == true
    fun enable(name: String) = moduleByName(name)?.setEnabled(true)
    fun disable(name: String) = moduleByName(name)?.setEnabled(false)
    fun toggle(name: String) = moduleByName(name)?.toggle()

    // ---- friends ----

    val friends: List<String> get() = Friends.all()
    fun isFriend(name: String): Boolean = Friends.isFriend(name)
    fun isFriend(entity: Entity): Boolean = Friends.isFriend(entity.name.string)
    fun addFriend(name: String) = Friends.add(name)
    fun removeFriend(name: String) = Friends.remove(name)

    // ---- Baritone ----

    /** The primary Baritone, null when Baritone could not load. */
    val baritone: IBaritone?
        get() = try {
            BaritoneAPI.getProvider().primaryBaritone
        } catch (t: Throwable) {
            null
        }

    fun baritoneGoto(x: Int, y: Int, z: Int): Boolean {
        val b = baritone ?: return false
        b.customGoalProcess.setGoalAndPath(GoalBlock(x, y, z))
        return true
    }

    fun baritoneGoto(x: Int, z: Int): Boolean {
        val b = baritone ?: return false
        b.customGoalProcess.setGoalAndPath(GoalXZ(x, z))
        return true
    }

    /** Runs a Baritone command without the prefix, e.g. "mine diamond_ore". */
    fun baritoneCommand(command: String): Boolean = baritone?.commandManager?.execute(command) ?: false
    fun baritoneStop() {
        baritone?.pathingBehavior?.cancelEverything()
    }

    val baritoneActive: Boolean get() = baritone?.pathingBehavior?.isPathing == true

    // ---- theme / colours ----

    /** The current accent colour of the client (ARGB). */
    val accent: Int get() = Theme.accentNow()
    fun accentAt(position: Float): Int = Theme.accentAt(position)
    fun rgb(r: Int, g: Int, b: Int, a: Int = 255): Int = (a and 255 shl 24) or (r and 255 shl 16) or (g and 255 shl 8) or (b and 255)
    fun withAlpha(color: Int, alpha: Int): Int = (color and 0xFFFFFF) or (alpha and 255 shl 24)

    // ---- keys ----

    /** GLFW key code (InputConstants.KEY_*) or a KeybindSetting value (mouse binds too). */
    fun isKeyDown(key: Int): Boolean {
        if (key == KeybindSetting.NONE) return false
        if (KeybindSetting.isMouse(key)) {
            val mouse = mc.mouseHandler
            return when (key - KeybindSetting.MOUSE) {
                InputConstants.MOUSE_BUTTON_LEFT -> mouse.isLeftPressed
                InputConstants.MOUSE_BUTTON_RIGHT -> mouse.isRightPressed
                InputConstants.MOUSE_BUTTON_MIDDLE -> mouse.isMiddlePressed
                else -> false
            }
        }
        return InputConstants.isKeyDown(key)
    }

    fun KeybindSetting.isDown(): Boolean = isKeyDown(get())

    // ---- settings sugar ----

    /** `speed()` reads a setting, the same as `speed.get()`. */
    operator fun <T> Setting<T>.invoke(): T = get()

    val NumberSetting.int: Int get() = getInt()
    val NumberSetting.float: Float get() = getFloat()
    val NumberSetting.double: Double get() = get()

    /** Shows the setting in ClickGUI only while the condition holds. */
    @Suppress("UNCHECKED_CAST")
    fun <S : Setting<*>> S.visible(condition: () -> Boolean): S {
        (this as Setting<Any?>).visibleWhen<Setting<Any?>> { condition() }
        return this
    }

    // ---- drawing helpers ----

    /** Text with the client font, top left at x, y. */
    fun Renderer2D.label(text: String, x: Float, y: Float, size: Float = 10f, color: Int = Theme.TEXT, shadow: Boolean = true) {
        if (shadow) textWithShadow(Fonts.MEDIUM, text, x, y, size, color) else text(Fonts.MEDIUM, text, x, y, size, color)
    }

    /** A shaded box in the world (a block outline-like cube). */
    fun World3D.box(box: AABB, color: Int, layer: World3D.Layer = World3D.Layer.FILL) {
        val mesh = mesh(layer)
        JapanFx.box(mesh, box.center, Vec3(box.xsize / 2, 0.0, 0.0), Vec3(0.0, box.ysize / 2, 0.0), Vec3(0.0, 0.0, box.zsize / 2), color)
        mesh.submit()
    }

    /** A glowing billboard sprite at a point. */
    fun World3D.glow(at: Vec3, radius: Double, color: Int) {
        val mesh = mesh(World3D.Layer.GLOW)
        JapanFx.glow(mesh, camera(), at, radius, color)
        mesh.submit()
    }

    /** A flat ring on the ground around a point. */
    fun World3D.ring(center: Vec3, radius: Double, width: Double, color: Int, segments: Int = 48) {
        val mesh = mesh(World3D.Layer.GLOW)
        JapanFx.ring(mesh, center, radius, width, color, segments)
        mesh.submit()
    }

    // ---- timers ----

    internal open val timerGuard: ScriptModule? get() = null

    /** Runs the block every [ms] milliseconds (tick resolution). In a module block: only while the module is on. */
    fun every(ms: Long, block: () -> Unit): ScriptTimer =
        ScriptTimer(ScriptManager.get().scheduler().schedule(scriptName, timerGuard, ms, maxOf(ms, 1L), block))

    /** Runs the block once after [ms] milliseconds. In a module block: dropped if the module is off by then. */
    fun after(ms: Long, block: () -> Unit): ScriptTimer =
        ScriptTimer(ScriptManager.get().scheduler().schedule(scriptName, timerGuard, ms, 0L, block))
}

class ScriptTimer internal constructor(private val task: dev.scripting.ScriptScheduler.Task) {
    fun cancel() = task.cancel()
}

/** The receiver of a script file: declares modules. */
abstract class ScriptApi : ScriptContext() {
    /**
     * Declares a module: it shows up in ClickGUI under [category], its settings are saved in configs.
     * The block runs once now, to declare settings and handlers.
     */
    fun module(
        name: String,
        description: String = "",
        category: Category = Category.MISC,
        key: Int = KeybindSetting.NONE,
        block: ModuleScope.() -> Unit
    ): ScriptModule {
        val module = ScriptModule(scriptName, name, description, category, key)
        ModuleScope(module).block()
        ScriptManager.get().declare(module)
        return module
    }
}

/** Inside `module(...) { }`: settings, handlers and module-bound timers. */
class ModuleScope internal constructor(val self: ScriptModule) : ScriptContext() {
    override val timerGuard: ScriptModule get() = self

    val enabled: Boolean get() = self.isEnabled
    fun disableSelf() = self.setEnabled(false)
    fun toggleSelf() = self.toggle()

    /** Inside onRender2D/onRender3D: the frame's partial tick. */
    val partialTicks: Float get() = self.partialTicks()
    val mouseX: Double get() = self.mouseX()
    val mouseY: Double get() = self.mouseY()

    // settings
    fun bool(name: String, default: Boolean, description: String = ""): BooleanSetting =
        self.setting(BooleanSetting(name, description, default))

    fun number(name: String, default: Double, min: Double, max: Double, step: Double, description: String = ""): NumberSetting =
        self.setting(NumberSetting(name, description, default, min, max, step))

    fun number(name: String, default: Int, min: Int, max: Int, step: Int = 1, description: String = ""): NumberSetting =
        number(name, default.toDouble(), min.toDouble(), max.toDouble(), step.toDouble(), description)

    fun mode(name: String, default: String, vararg modes: String, description: String = ""): ModeSetting =
        self.setting(ModeSetting(name, description, default, if (modes.isEmpty()) listOf(default) else modes.toList()))

    fun text(name: String, default: String = "", description: String = ""): TextSetting =
        self.setting(TextSetting(name, description, default))

    fun color(name: String, default: Int, description: String = ""): ColorSetting =
        self.setting(ColorSetting(name, description, default))

    /** Takes 0xFFRRGGBB literals as they are (Kotlin reads them as Long). */
    fun color(name: String, default: Long, description: String = ""): ColorSetting = color(name, default.toInt(), description)

    fun keybind(name: String, default: Int = KeybindSetting.NONE, description: String = ""): KeybindSetting =
        self.setting(KeybindSetting(name, description, default))

    // handlers
    fun onEnable(block: () -> Unit) = self.onEnable { block() }
    fun onDisable(block: () -> Unit) = self.onDisable { block() }
    fun onTick(block: () -> Unit) = self.onTick { block() }
    fun onRender2D(block: (Renderer2D) -> Unit) = self.onRender2D { block(it) }
    fun onRender3D(block: (World3D) -> Unit) = self.onRender3D { block(it) }
    fun onPacketReceive(block: (Packet<*>) -> Unit) = self.onPacketReceive { block(it) }
    fun onPacketSend(block: (Packet<*>) -> Unit) = self.onPacketSend { block(it) }
    fun onChat(block: (String) -> Unit) = self.onChat { block(it) }

    /** Cancels the packet / chat message being handled. */
    fun cancel() = self.cancel()
}
