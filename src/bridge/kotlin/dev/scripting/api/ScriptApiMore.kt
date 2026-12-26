package dev.scripting.api

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import dev.boot.Ruhtles
import dev.core.command.Command
import dev.core.module.Category
import dev.core.module.Module
import dev.core.module.ModuleLocks
import dev.core.module.presets.ModulePresets
import dev.core.module.setting.BooleanSetting
import dev.core.module.setting.ColorSetting
import dev.core.module.setting.KeybindSetting
import dev.core.module.setting.ModeSetting
import dev.core.module.setting.MultiModeSetting
import dev.core.module.setting.NumberSetting
import dev.core.module.setting.Setting
import dev.core.module.setting.TextSetting
import dev.features.combat.aura.AttackAura
import dev.game.ClientSounds
import dev.game.inventory.InventoryActions
import dev.gfx.canvas.Icon
import dev.gfx.canvas.Renderer2D
import dev.gfx.world.JapanFx
import dev.gfx.world.Projector
import dev.gfx.world.World3D
import dev.scripting.ScriptManager
import dev.scripting.ScriptModule
import dev.scripting.ScriptScreen
import dev.ui.hud.HudStyle
import dev.ui.kit.Theme
import net.minecraft.client.KeyMapping
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.core.Holder
import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvent
import net.minecraft.world.InteractionHand
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.EntityHitResult
import net.minecraft.world.phys.HitResult
import net.minecraft.world.phys.Vec3
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

// =====================================================================================================================
// Script header annotations
// =====================================================================================================================

/** `@file:Import("utils.kts")` — compiles the named scripts (relative to the scripts folder) together with this one. */
@Target(AnnotationTarget.FILE)
@Repeatable
@Retention(AnnotationRetention.SOURCE)
annotation class Import(vararg val paths: String)

/** `@file:Permissions("net", "files")` — lets the script use http and its own files. */
@Target(AnnotationTarget.FILE)
@Repeatable
@Retention(AnnotationRetention.SOURCE)
annotation class Permissions(vararg val names: String)

// =====================================================================================================================
// Other modules
// =====================================================================================================================

/** Every module of the client (built-in and scripts). */
val ScriptContext.modules: List<Module> get() = Ruhtles.MODULES.getAll()
fun ScriptContext.modules(category: Category): List<Module> = Ruhtles.MODULES.get(category)

fun Module.setting(name: String): Setting<*>? = settings.firstOrNull { it.name.equals(name, ignoreCase = true) }

/** `moduleByName("AttackAura")?.get("Range")` — the value of a setting, null if there is none. */
operator fun Module.get(name: String): Any? = setting(name)?.get()

/** `moduleByName("AttackAura")?.set("Range", 4.2)` (or `m["Range"] = 4.2`). */
@Suppress("UNCHECKED_CAST")
operator fun Module.set(name: String, value: Any?) {
    val s = setting(name) ?: throw IllegalArgumentException("$this has no setting \"$name\"")
    when (s) {
        is NumberSetting -> s.set((value as Number).toDouble())
        is BooleanSetting -> s.set(value as Boolean)
        is ModeSetting -> s.set(value.toString())
        is TextSetting -> s.set(value.toString())
        is ColorSetting -> s.set((value as Number).toInt())
        is KeybindSetting -> s.set((value as Number).toInt())
        is MultiModeSetting -> s.set((value as Iterable<*>).map { it.toString() }.toSet())
        else -> (s as Setting<Any?>).set(value)
    }
}

fun Module.number(name: String): Double = (setting(name) as? NumberSetting)?.get() ?: Double.NaN
fun Module.bool(name: String): Boolean = (setting(name) as? BooleanSetting)?.get() ?: false
fun Module.string(name: String): String = setting(name)?.get()?.toString() ?: ""

/** The module's bind (InputConstants.KEY_* or a mouse bind), -1 for none. */
var Module.bindKey: Int
    get() = bind.get()
    set(value) = bind.set(value)

fun ScriptContext.presets(module: String): List<String> = moduleByName(module)?.let { ModulePresets.list(it) } ?: emptyList()
fun ScriptContext.preset(module: String, preset: String): Boolean = moduleByName(module)?.let { ModulePresets.apply(it, preset) } ?: false

/** Keeps a module from turning on and from handling events for the given number of ticks. */
fun ScriptContext.block(module: Module, ticks: Int) = ModuleLocks.block(module, ticks)
fun ScriptContext.block(name: String, ticks: Int) { moduleByName(name)?.let { ModuleLocks.block(it, ticks) } }
fun ScriptContext.unblock(module: Module) = ModuleLocks.unblock(module)
fun ScriptContext.isBlocked(module: Module): Boolean = ModuleLocks.blocked(module)

/** Runs the block with the module locked (it can't act or turn on meanwhile). */
inline fun <T> ScriptContext.suppress(module: Module, block: () -> T): T {
    ModuleLocks.hold(module)
    try {
        return block()
    } finally {
        ModuleLocks.release(module)
    }
}

// ---- combat data ----

private fun aura(): AttackAura? = try { Ruhtles.MODULES.get(AttackAura::class.java) } catch (t: Throwable) { null }

/** The current AttackAura target, null when it has none or is off. */
val ScriptContext.auraTarget: Entity? get() = aura()?.takeIf { it.isEnabled }?.target

/** AttackAura is on and has a target. */
val ScriptContext.isAttacking: Boolean get() = auraTarget != null

// =====================================================================================================================
// Module events
// =====================================================================================================================

fun ModuleScope.onModuleToggle(block: (Module, Boolean) -> Unit) =
    self.on<Array<Any>>(ScriptModule.MODULE_TOGGLE) { block(it[0] as Module, it[1] as Boolean) }

fun ModuleScope.onJoin(block: () -> Unit) = self.on<Any?>(ScriptModule.JOIN) { block() }
fun ModuleScope.onLeave(block: () -> Unit) = self.on<Any?>(ScriptModule.LEAVE) { block() }
fun ModuleScope.onDeath(block: (String) -> Unit) = self.on<String>(ScriptModule.DEATH) { block(it) }
fun ModuleScope.onRespawn(block: () -> Unit) = self.on<Any?>(ScriptModule.RESPAWN) { block() }
fun ModuleScope.onDimensionChange(block: (String) -> Unit) = self.on<Any>(ScriptModule.DIMENSION) { block(it.toString()) }
fun ModuleScope.onDamage(block: (Float) -> Unit) = self.on<Float>(ScriptModule.DAMAGE) { block(it) }
fun ModuleScope.onAttack(block: (Entity) -> Unit) = self.on<Entity>(ScriptModule.ATTACK) { block(it) }
fun ModuleScope.onBlockBreak(block: (BlockPos) -> Unit) = self.on<BlockPos>(ScriptModule.BLOCK_BREAK) { block(it) }
fun ModuleScope.onBlockPlace(block: (BlockHitResult) -> Unit) = self.on<BlockHitResult>(ScriptModule.BLOCK_PLACE) { block(it) }
fun ModuleScope.onInventoryChange(block: () -> Unit) = self.on<Any?>(ScriptModule.INVENTORY) { block() }
fun ModuleScope.onContainerOpen(block: (Screen) -> Unit) = self.on<Screen>(ScriptModule.CONTAINER_OPEN) { block(it) }
fun ModuleScope.onContainerClose(block: () -> Unit) = self.on<Any?>(ScriptModule.CONTAINER_CLOSE) { block() }

// =====================================================================================================================
// World queries
// =====================================================================================================================

/** Positions of the block within radius (max 32) of the player, nearest first, at most limit. */
fun ScriptContext.findBlocks(block: Block, radius: Int = 16, limit: Int = 256): List<BlockPos> {
    val r = radius.coerceIn(1, 32)
    val center = player.blockPosition()
    val out = ArrayList<BlockPos>()
    for (pos in BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
        if (level.getBlockState(pos).`is`(block)) out.add(pos.immutable())
    }
    out.sortBy { it.distSqr(center) }
    return if (out.size > limit) out.subList(0, limit) else out
}

fun ScriptContext.blockAt(pos: BlockPos): BlockState = level.getBlockState(pos)

/** Entities of the type within range, nearest first, without yourself. */
inline fun <reified T : Entity> ScriptContext.entities(range: Double = 64.0): List<T> {
    val me = player
    return level.entitiesForRendering().filterIsInstance<T>().filter { it !== me && me.distanceTo(it) <= range }.sortedBy { me.distanceTo(it) }
}

fun ScriptContext.players(range: Double = 64.0): List<Player> = entities<Player>(range)
fun ScriptContext.nearestPlayer(range: Double = 64.0, friends: Boolean = false): Player? =
    players(range).firstOrNull { friends || !isFriend(it) }

/** What the crosshair points at (the game's own hit result). */
val ScriptContext.crosshair: HitResult? get() = mc.hitResult
val ScriptContext.lookingAtEntity: Entity? get() = (mc.hitResult as? EntityHitResult)?.entity
val ScriptContext.lookingAtBlock: BlockPos?
    get() = (mc.hitResult as? BlockHitResult)?.takeIf { it.type == HitResult.Type.BLOCK }?.blockPos

/** A block ray cast from the eyes along the view. */
fun ScriptContext.raycast(range: Double = 5.0): HitResult = player.pick(range, 1f, false)

// =====================================================================================================================
// Actions
// =====================================================================================================================

fun ScriptContext.swingHand(hand: InteractionHand = InteractionHand.MAIN_HAND) =
    player.swing(hand, player.getItemInHand(hand).attackAnimation, false)

/** Attacks an entity like a left click (aim first with lookAt/rotate). */
fun ScriptContext.attack(entity: Entity) {
    val gm = mc.gameMode ?: return
    gm.attack(player, entity)
    swingHand()
}

/** Right clicks the face of a block (places the held block next to it). */
fun ScriptContext.placeBlock(against: BlockPos, face: Direction = Direction.UP, hand: InteractionHand = InteractionHand.MAIN_HAND): Boolean {
    val gm = mc.gameMode ?: return false
    val hit = BlockHitResult(Vec3.atCenterOf(against).add(face.stepX * 0.5, face.stepY * 0.5, face.stepZ * 0.5), face, against, false)
    val result = gm.useItemOn(player, hand, hit)
    if (result.consumesAction()) swingHand(hand)
    return result.consumesAction()
}

/** Starts breaking a block; call mineBlock every tick until it breaks. */
fun ScriptContext.breakBlock(pos: BlockPos, face: Direction = Direction.UP): Boolean {
    val gm = mc.gameMode ?: return false
    val started = gm.startDestroyBlock(pos, face)
    swingHand()
    return started
}

fun ScriptContext.mineBlock(pos: BlockPos, face: Direction = Direction.UP): Boolean {
    val gm = mc.gameMode ?: return false
    val going = gm.continueDestroyBlock(pos, face)
    swingHand()
    return going
}

/** Uses the held item (eat, throw, bow...). */
fun ScriptContext.useItem(hand: InteractionHand = InteractionHand.MAIN_HAND): Boolean =
    mc.gameMode?.useItem(player, hand)?.consumesAction() ?: false

/** Clicks a slot of the open container (menu slot numbers), through the client's click queue. */
fun ScriptContext.clickSlot(slot: Int) = InventoryActions.get().enqueue(InventoryActions.Click.pickup(slot))
fun ScriptContext.quickMoveSlot(slot: Int) = InventoryActions.get().enqueue(InventoryActions.Click.quickMove(slot))
fun ScriptContext.dropSlot(slot: Int) = InventoryActions.get().enqueue(InventoryActions.Click.throwStack(slot))

/** Drops the held item (the whole stack when all). */
fun ScriptContext.dropItem(all: Boolean = false) {
    val slot = InventoryActions.menuSlot(player.inventory.selectedSlot)
    InventoryActions.get().enqueue(InventoryActions.Click(slot, if (all) 1 else 0, net.minecraft.world.inventory.ContainerInput.THROW))
}

// ---- movement ----

var ScriptContext.velocity: Vec3
    get() = player.deltaMovement
    set(value) = player.setDeltaMovement(value)

fun ScriptContext.setVelocity(x: Double, y: Double, z: Double) = player.setDeltaMovement(x, y, z)
fun ScriptContext.jump() { if (player.onGround()) player.jumpFromGround() }
fun ScriptContext.sprint(on: Boolean = true) { player.isSprinting = on }

private fun ScriptContext.keyMapping(name: String): KeyMapping = when (name.lowercase()) {
    "forward", "w" -> mc.options.keyUp
    "back", "s" -> mc.options.keyDown
    "left", "a" -> mc.options.keyLeft
    "right", "d" -> mc.options.keyRight
    "jump", "space" -> mc.options.keyJump
    "sneak", "shift" -> mc.options.keyShift
    "sprint" -> mc.options.keySprint
    "attack" -> mc.options.keyAttack
    "use" -> mc.options.keyUse
    else -> throw IllegalArgumentException("unknown key \"$name\": forward, back, left, right, jump, sneak, sprint, attack, use")
}

/** Holds a movement key down (true) or lets it go (false): "forward", "back", "left", "right", "jump", "sneak", "sprint", "attack", "use". */
fun ScriptContext.hold(key: String, down: Boolean = true) = keyMapping(key).setDown(down)

/** Presses a key for the given ticks, then lets it go. */
fun ScriptContext.press(key: String, ticks: Int = 1) {
    val mapping = keyMapping(key)
    mapping.setDown(true)
    after(ticks.coerceAtLeast(1) * 50L) { mapping.setDown(false) }
}

fun ScriptContext.sneak(on: Boolean = true) = hold("sneak", on)

// =====================================================================================================================
// UI: screens, commands, sounds
// =====================================================================================================================

/** Opens a window in the client's look: `openScreen("Title") { label("…"); button("OK") { close() } }`. */
fun ScriptContext.openScreen(title: String, width: Float = 260f, block: ScriptScreen.() -> Unit): ScriptScreen {
    val screen = ScriptScreen(scriptName, title, width)
    screen.block()
    ScriptManager.get().runOnGame { mc.gui.setScreen(screen) }
    return screen
}

fun ScriptScreen.button(text: String, action: () -> Unit): ScriptScreen.Button = button(text, Runnable { action() })
fun ScriptScreen.toggle(text: String, value: Boolean = false, action: (Boolean) -> Unit = {}): ScriptScreen.Toggle = toggle(text, value) { action(it) }
fun ScriptScreen.field(placeholder: String = "", text: String = "", onChange: (String) -> Unit = {}): ScriptScreen.TextField =
    textField(placeholder, text) { onChange(it) }
fun ScriptScreen.list(items: List<String>, rows: Int = 5, action: (String) -> Unit): ScriptScreen.ListBox = list(items, rows) { action(it) }
fun ScriptScreen.onClosed(action: () -> Unit) = onClose(Runnable { action() })

/** A chat command `.name args…` (the client prefix), removed when the script unloads. False if the name is taken. */
fun ScriptContext.command(name: String, description: String = "", action: (Array<String>) -> Unit): Boolean {
    val owner = scriptName
    val command = object : Command(name.lowercase(), "." + name.lowercase(), description) {
        override fun run(args: Array<String>) {
            try {
                action(args)
            } catch (t: Throwable) {
                ScriptManager.get().runtimeError(owner, null, "command $name", t)
            }
        }
    }
    return ScriptManager.get().addCommand(owner, command)
}

/** One of the client's sounds: MODULE_ON, MODULE_OFF, GUI_OPEN, GUI_CLOSE, NOTIFY, NOTIFY_ERROR, DEATH, KIRISUTE, COMBO_0..7. */
fun ScriptContext.sound(sound: ClientSounds.Sound, volume: Float = 1f) = ClientSounds.play(sound, volume)
fun ScriptContext.sound(name: String, volume: Float = 1f) = ClientSounds.play(ClientSounds.Sound.valueOf(name.uppercase()), volume)

/** A vanilla sound, e.g. `vanillaSound(SoundEvents.EXPERIENCE_ORB_PICKUP)`. */
fun ScriptContext.vanillaSound(event: SoundEvent, volume: Float = 1f, pitch: Float = 1f) =
    mc.soundManager.play(SimpleSoundInstance.forUI(event, pitch, volume))

fun ScriptContext.vanillaSound(event: Holder<SoundEvent>, volume: Float = 1f, pitch: Float = 1f) =
    mc.soundManager.play(SimpleSoundInstance.forUI(event.value(), pitch, volume))

// =====================================================================================================================
// More drawing
// =====================================================================================================================

/** Vertical gradient. */
fun Renderer2D.gradientRect(x: Float, y: Float, width: Float, height: Float, top: Int, bottom: Int, radius: Float = 0f) =
    gradient(x, y, width, height, radius, top, top, bottom, bottom)

fun Renderer2D.horizontalGradient(x: Float, y: Float, width: Float, height: Float, left: Int, right: Int, radius: Float = 0f) =
    gradient(x, y, width, height, radius, left, right, right, left)

/** A soft glow (shadow) of a colour around a rectangle. */
fun Renderer2D.glowRect(x: Float, y: Float, width: Float, height: Float, color: Int, radius: Float = 6f, softness: Float = 14f) =
    shadow(x, y, width, height, radius, softness, color)

/** A texture by id, e.g. "minecraft:textures/item/diamond.png" or "ruhtles:textures/gui/logo.png". */
fun Renderer2D.image(id: String, x: Float, y: Float, width: Float, height: Float, radius: Float = 0f, color: Int = -1) =
    texture(Identifier.parse(id), x, y, width, height, radius, color)

fun Renderer2D.icon(icon: Icon, centerX: Float, centerY: Float, size: Float = HudStyle.ICON, color: Int = Theme.TEXT) =
    HudStyle.icon(this, icon, centerX, centerY, size, color)

/** Text centred over a world position (in onRender2D); false when the point is behind the camera. */
fun Renderer2D.textAt(world: Vec3, text: String, color: Int = Theme.TEXT, size: Float = 10f, background: Boolean = true): Boolean {
    val screen = Projector.toScreen(world) ?: return false
    val w = Theme.MEDIUM.width(text, size)
    val x = screen[0] - w / 2
    if (background) rect(x - 4, screen[1] - size / 2 - 3, w + 8, size + 6, 4f, 0x99000000.toInt())
    text(Theme.MEDIUM, text, x, Theme.textY(Theme.MEDIUM, size, screen[1]), size, color)
    return true
}

/** A label above an entity's head. */
fun Renderer2D.nameTag(entity: Entity, text: String, color: Int = Theme.TEXT, size: Float = 10f): Boolean =
    textAt(entity.position().add(0.0, entity.bbHeight + 0.5, 0.0), text, color, size)

/** A line in the world (a thin camera-facing strip). */
fun World3D.line(from: Vec3, to: Vec3, color: Int, width: Double = 0.03, layer: World3D.Layer = World3D.Layer.GLOW) {
    val mesh = mesh(layer)
    JapanFx.streak(mesh, camera(), from, to, width, color, color)
    mesh.submit()
}

/** A line from just in front of the camera to the middle of the entity. */
fun World3D.tracer(entity: Entity, color: Int, width: Double = 0.02) {
    val mc = net.minecraft.client.Minecraft.getInstance()
    val look = mc.player?.getViewVector(1f) ?: Vec3(0.0, 0.0, 1.0)
    line(camera().add(look.scale(0.6)), entity.boundingBox.center, color, width, World3D.Layer.GLOW_XRAY)
}

/** A filled block cube. */
fun World3D.fillBlock(pos: BlockPos, color: Int, layer: World3D.Layer = World3D.Layer.FILL) {
    val mesh = mesh(layer)
    val center = Vec3.atCenterOf(pos)
    JapanFx.box(mesh, center, Vec3(0.5, 0.0, 0.0), Vec3(0.0, 0.5, 0.0), Vec3(0.0, 0.0, 0.5), color)
    mesh.submit()
}

/** The 12 edges of a box. */
fun World3D.outlineBox(box: AABB, color: Int, width: Double = 0.02) {
    val xs = doubleArrayOf(box.minX, box.maxX)
    val ys = doubleArrayOf(box.minY, box.maxY)
    val zs = doubleArrayOf(box.minZ, box.maxZ)
    for (y in ys) for (z in zs) line(Vec3(xs[0], y, z), Vec3(xs[1], y, z), color, width)
    for (x in xs) for (z in zs) line(Vec3(x, ys[0], z), Vec3(x, ys[1], z), color, width)
    for (x in xs) for (y in ys) line(Vec3(x, y, zs[0]), Vec3(x, y, zs[1]), color, width)
}

// =====================================================================================================================
// Data: storage, http, files, clipboard
// =====================================================================================================================

/** Persistent key/value storage of a script, saved as JSON in scripts/.data/<script>.json. */
class ScriptStorage internal constructor(private val script: String) {
    private val file = ScriptManager.get().dataFile(script)
    private val json: JsonObject = try {
        if (Files.isRegularFile(file)) JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).asJsonObject else JsonObject()
    } catch (t: Throwable) {
        JsonObject()
    }

    val keys: Set<String> get() = json.keySet()
    operator fun contains(key: String): Boolean = json.has(key)

    operator fun get(key: String): Any? {
        val e = json.get(key) ?: return null
        if (e.isJsonNull) return null
        if (e is JsonPrimitive) return when {
            e.isBoolean -> e.asBoolean
            e.isNumber -> e.asDouble
            else -> e.asString
        }
        return e.toString()
    }

    operator fun set(key: String, value: Any?) {
        json.add(key, toJson(value))
        save()
    }

    fun string(key: String, default: String = ""): String = (json.get(key) as? JsonPrimitive)?.asString ?: default
    fun int(key: String, default: Int = 0): Int = (json.get(key) as? JsonPrimitive)?.takeIf { it.isNumber }?.asInt ?: default
    fun double(key: String, default: Double = 0.0): Double = (json.get(key) as? JsonPrimitive)?.takeIf { it.isNumber }?.asDouble ?: default
    fun bool(key: String, default: Boolean = false): Boolean = (json.get(key) as? JsonPrimitive)?.takeIf { it.isBoolean }?.asBoolean ?: default
    fun stringList(key: String): List<String> = json.get(key)?.takeIf { it.isJsonArray }?.asJsonArray?.map { it.asString } ?: emptyList()

    fun remove(key: String) {
        json.remove(key)
        save()
    }

    fun clear() {
        for (k in json.keySet().toList()) json.remove(k)
        save()
    }

    private fun toJson(value: Any?): JsonElement = when (value) {
        null -> JsonNull.INSTANCE
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is String -> JsonPrimitive(value)
        is Iterable<*> -> com.google.gson.JsonArray().also { a -> value.forEach { a.add(toJson(it)) } }
        else -> JsonPrimitive(value.toString())
    }

    private fun save() {
        try {
            Files.createDirectories(file.parent)
            Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8)
        } catch (t: Throwable) {
            ScriptManager.get().runtimeError(script, null, "storage", t)
        }
    }

    internal companion object {
        val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
        val ALL = ConcurrentHashMap<String, ScriptStorage>()
    }
}

val ScriptContext.storage: ScriptStorage get() = ScriptStorage.ALL.computeIfAbsent(scriptName) { ScriptStorage(it) }

/** An HTTP answer. status is -1 when the request failed (error holds why). */
class HttpResult(val status: Int, val body: String, val error: String?) {
    val ok: Boolean get() = status in 200..299
    fun json(): JsonElement = JsonParser.parseString(body)
}

/** Asynchronous HTTP, needs @file:Permissions("net"). Callbacks run on the game thread. */
class ScriptHttp internal constructor(private val script: String) {
    fun get(url: String, headers: Map<String, String> = emptyMap(), callback: (HttpResult) -> Unit) =
        send(HttpRequest.newBuilder(URI.create(url)).GET(), headers, callback)

    fun post(url: String, body: String, contentType: String = "application/json", headers: Map<String, String> = emptyMap(), callback: (HttpResult) -> Unit = {}) =
        send(HttpRequest.newBuilder(URI.create(url)).header("Content-Type", contentType).POST(HttpRequest.BodyPublishers.ofString(body)), headers, callback)

    private fun send(builder: HttpRequest.Builder, headers: Map<String, String>, callback: (HttpResult) -> Unit) {
        ScriptManager.get().require(script, "net")
        builder.timeout(Duration.ofSeconds(20))
        headers.forEach { (k, v) -> builder.header(k, v) }
        CLIENT.sendAsync(builder.build(), HttpResponse.BodyHandlers.ofString()).whenComplete { response, error ->
            val result = if (error != null) HttpResult(-1, "", error.toString()) else HttpResult(response.statusCode(), response.body() ?: "", null)
            ScriptManager.get().runOnGame {
                try {
                    callback(result)
                } catch (t: Throwable) {
                    ScriptManager.get().runtimeError(script, null, "http callback", t)
                }
            }
        }
    }

    internal companion object {
        val CLIENT: HttpClient = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build()
    }
}

val ScriptContext.http: ScriptHttp get() = ScriptHttp(scriptName)

/** The script's own folder scripts/.files/<script>/, needs @file:Permissions("files"). */
class ScriptFiles internal constructor(private val script: String) {
    private fun path(name: String): java.nio.file.Path {
        ScriptManager.get().require(script, "files")
        val root = ScriptManager.get().filesDir(script).toAbsolutePath().normalize()
        val p = root.resolve(name).normalize()
        if (!p.startsWith(root)) throw SecurityException("$name is outside the script's folder")
        return p
    }

    fun read(name: String): String = path(name).let { if (Files.isRegularFile(it)) Files.readString(it, StandardCharsets.UTF_8) else "" }
    fun write(name: String, text: String) { val p = path(name); Files.createDirectories(p.parent); Files.writeString(p, text, StandardCharsets.UTF_8) }
    fun append(name: String, text: String) = write(name, read(name) + text)
    fun exists(name: String): Boolean = Files.exists(path(name))
    fun delete(name: String): Boolean = Files.deleteIfExists(path(name))
    fun list(): List<String> {
        val root = path(".")
        if (!Files.isDirectory(root)) return emptyList()
        Files.list(root).use { stream -> return stream.map { it.fileName.toString() }.sorted().toList() }
    }
}

val ScriptContext.files: ScriptFiles get() = ScriptFiles(scriptName)

/** The system clipboard. */
var ScriptContext.clipboard: String
    get() = mc.keyboardHandler.clipboard
    set(value) {
        mc.keyboardHandler.clipboard = value
    }
