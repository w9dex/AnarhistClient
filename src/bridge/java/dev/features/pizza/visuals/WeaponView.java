package dev.features.pizza.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.core.event.game.TickEvent;
import dev.core.event.pizza.CombatEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.features.pizza.logic.CherryWeapons;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WeaponView extends Module {
    private static final List<String> LOOKS = List.of("Normal", "Transparent", "Tint", "Glow", "Hidden");

    public final NumberSetting x = add(new NumberSetting("Offset X", "Moves the weapon sideways", 0, -1, 1, 0.01));
    public final NumberSetting y = add(new NumberSetting("Offset Y", "Moves the weapon up and down", 0, -1, 1, 0.01));
    public final NumberSetting z = add(new NumberSetting("Offset Z", "Moves the weapon closer or further", 0, -1, 1, 0.01));
    public final NumberSetting rotateX = add(new NumberSetting("Rotate X", "Tilts the weapon up and down", 0, -180, 180, 1));
    public final NumberSetting rotateY = add(new NumberSetting("Rotate Y", "Turns the weapon left and right", 0, -180, 180, 1));
    public final NumberSetting rotateZ = add(new NumberSetting("Rotate Z", "Rolls the weapon", 0, -180, 180, 1));
    public final NumberSetting scale = add(new NumberSetting("Scale", "Makes the weapon bigger or smaller", 1, 0.2, 3, 0.05));
    public final NumberSetting fov = add(new NumberSetting("Viewmodel FOV",
        "How wide the weapon is seen, like viewmodel_fov; 0 keeps the game's FOV", 0, 0, 130, 1));
    public final NumberSetting bob = add(new NumberSetting("Bob", "How much the weapon sways while you walk and lags behind fast turns", 1, 0, 3, 0.05));
    public final NumberSetting kick = add(new NumberSetting("Shot Kick", "How far the weapon jumps back and up on your shots", 1, 0, 3, 0.05));
    public final ModeSetting look = add(new ModeSetting("Look", "How the weapon and arms are drawn", "Normal", LOOKS));
    public final NumberSetting alpha = add(new NumberSetting("Alpha", "How visible the see-through weapon is", 0.5, 0.05, 1, 0.05)
        .visibleWhen(() -> look.is("Transparent")));
    public final ColorSetting color = add(new ColorSetting("Color", "The tint or the glow of the weapon, the tint's alpha makes it see-through", 0xFFE8343F)
        .visibleWhen(() -> look.is("Tint") || look.is("Glow")));
    public final ModeSetting skin = add(new ModeSetting("Skin",
        "Draws another weapon's model in place of yours; works for weapons you held this session, and their grip may sit off",
        "Off", skins()));

    private static final float PIVOT_X = 0.25f, PIVOT_Y = -0.25f, PIVOT_Z = -0.6f;
    static final int MARK = 0x00C0FFEE;
    private static final float HAND_FOV = 70;

    private static volatile @Nullable WeaponView instance;
    private static boolean drawing;

    private final Map<String, Identifier> models = new HashMap<>();
    private final Map<String, ItemStack> skinStacks = new HashMap<>();
    private long shotAt;
    private float swayYaw, swayPitch;
    private float lastYaw, lastPitch;
    private long lastFrame;

    public WeaponView() {
        super("WeaponView", "CherryPizza: CS:GO like view model of your weapon: offset, turn, FOV, bob, kick, look and skin", Category.RENDER);
        instance = this;
    }

    private static List<String> skins() {
        List<String> list = new ArrayList<>();
        list.add("Off");
        list.addAll(CherryWeapons.knownWeapons());
        return list;
    }

    private static @Nullable WeaponView active() {
        WeaponView module = instance;
        if (module == null || !module.isEnabled()) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson()) return null;
        return module;
    }

    public static boolean owns(Display.ItemDisplay display) {
        WeaponView module = active();
        if (module == null) return false;
        Minecraft mc = Minecraft.getInstance();
        Entity vehicle = display.getVehicle();
        if (vehicle != mc.player) return false;
        return !CherryWeapons.held().isEmpty();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        for (Entity passenger : mc.player.getPassengers()) {
            if (!(passenger instanceof Display.ItemDisplay display)) continue;
            String weapon = CherryWeapons.weaponOf(display);
            if (weapon == null || display.itemRenderState() == null) continue;
            Identifier model = display.itemRenderState().itemStack().get(DataComponents.ITEM_MODEL);
            if (model != null) models.put(weapon, model);
        }
    }

    @EventHandler
    private void onShot(CombatEvent.Shot shot) {
        shotAt = System.currentTimeMillis();
    }

    public static @Nullable ItemStack skinFor(Display.ItemDisplay display) {
        WeaponView module = active();
        if (module == null || module.skin.is("Off")) return null;
        String own = CherryWeapons.weaponOf(display);
        if (own == null || own.equals(module.skin.get())) return null;
        Identifier model = module.models.get(module.skin.get());
        Display.ItemDisplay.ItemRenderState state = display.itemRenderState();
        if (model == null || state == null) return null;
        String key = module.skin.get() + "|" + state.itemStack().getItem();
        return module.skinStacks.computeIfAbsent(key, k -> {
            ItemStack stack = state.itemStack().copy();
            stack.set(DataComponents.ITEM_MODEL, model);
            return stack;
        });
    }

    public static boolean hidden() {
        WeaponView module = active();
        return module != null && module.look.is("Hidden");
    }

    public static int glow() {
        WeaponView module = active();
        return module != null && module.look.is("Glow") ? module.color.getColor() | 0xFF000000 : 0;
    }

    private static int lookColor() {
        WeaponView module = active();
        if (module == null) return 0;
        if (module.look.is("Transparent")) return (Math.round(module.alpha.getFloat() * 255) << 24) | 0xFFFFFF;
        if (module.look.is("Tint")) {
            int c = module.color.getColor();
            return (c >>> 24) == 0 ? c | 0x01000000 : c;
        }
        if (module.look.is("Glow")) return dev.lib.Color.lerp(module.color.getColor() | 0xFF000000, 0xFFFFFFFF, 0.25f);
        return 0;
    }

    public static void beginDraw() {
        drawing = true;
    }

    public static void endDraw() {
        drawing = false;
    }

    public static int[] markTints(int[] tints) {
        if (!drawing) return tints;
        int color = lookColor();
        if (color == 0) return tints;
        int[] marked = Arrays.copyOf(tints, tints.length + 2);
        marked[tints.length] = color;
        marked[tints.length + 1] = MARK;
        return marked;
    }

    public static int colorOf(int[] tints) {
        int n = tints.length;
        return n >= 2 && tints[n - 1] == MARK ? tints[n - 2] : 0;
    }

    public static void applyDisplay(PoseStack pose) {
        WeaponView module = active();
        if (module == null) return;
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        Matrix4f rotation = new Matrix4f().rotation(camera.rotation());
        Matrix4f change = new Matrix4f(rotation).mul(module.view(camera.getFov(), 1)).mul(new Matrix4f(rotation).invert());
        premultiply(pose, change);
    }

    public static void applyTestGun(PoseStack pose, HumanoidArm arm) {
        WeaponView module = active();
        if (module == null) return;
        if (module.look.is("Hidden")) {
            pose.scale(0, 0, 0);
            return;
        }
        premultiply(pose, module.view(HAND_FOV, arm == HumanoidArm.RIGHT ? 1 : -1));
        drawing = true;
    }

    private static void premultiply(PoseStack pose, Matrix4f change) {
        Matrix4f current = new Matrix4f(pose.last().pose());
        Matrix4f inverse = new Matrix4f(current);
        if (Math.abs(inverse.determinant()) < 1e-12f) return;
        inverse.invert();
        pose.mulPose(inverse.mul(change).mul(current));
    }

    private Matrix4f view(float worldFov, float side) {
        sway();
        Minecraft mc = Minecraft.getInstance();
        float amount = bob.getFloat();
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float walk = mc.player.avatarState().getBackwardsInterpolatedWalkDistance(partial);
        float steps = mc.player.avatarState().getInterpolatedBob(partial);
        float bobX = Mth.sin(walk * (float) Math.PI) * steps * 0.2f * amount;
        float bobY = -Math.abs(Mth.cos(walk * (float) Math.PI) * steps) * 0.4f * amount;
        float bobRoll = Mth.sin(walk * (float) Math.PI) * steps * 3 * amount;

        long since = System.currentTimeMillis() - shotAt;
        float k = since >= 0 && since < 250 ? (float) Math.pow(1 - since / 250f, 2) * kick.getFloat() : 0;

        Matrix4f m = new Matrix4f();
        if (fov.getFloat() > 0 && worldFov > 1) {
            float ratio = (float) (Math.tan(Math.toRadians(worldFov / 2)) / Math.tan(Math.toRadians(fov.getFloat() / 2)));
            m.scale(ratio, ratio, 1);
        }
        m.translate(x.getFloat() * side + bobX, y.getFloat() + bobY + 0.015f * k, z.getFloat() + 0.08f * k);
        m.translate(PIVOT_X * side, PIVOT_Y, PIVOT_Z);
        m.rotateY((float) Math.toRadians((rotateY.getFloat() + swayYaw) * side));
        m.rotateX((float) Math.toRadians(rotateX.getFloat() + swayPitch + 6 * k));
        m.rotateZ((float) Math.toRadians((rotateZ.getFloat() + bobRoll) * side));
        float s = scale.getFloat();
        m.scale(s, s, s);
        m.translate(-PIVOT_X * side, -PIVOT_Y, -PIVOT_Z);
        return m;
    }

    private void sway() {
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0 : Math.min(0.1f, (now - lastFrame) / 1e9f);
        boolean fresh = lastFrame == 0 || now - lastFrame > 500_000_000L;
        lastFrame = now;
        float yaw = camera.yRot(), pitch = camera.xRot();
        float dYaw = Mth.wrapDegrees(yaw - lastYaw), dPitch = pitch - lastPitch;
        lastYaw = yaw;
        lastPitch = pitch;
        if (fresh || Math.abs(dYaw) > 90) dYaw = dPitch = 0;
        float amount = bob.getFloat();
        swayYaw = Mth.clamp(swayYaw + dYaw * 0.12f * amount, -12 * amount, 12 * amount);
        swayPitch = Mth.clamp(swayPitch + dPitch * 0.12f * amount, -8 * amount, 8 * amount);
        float back = (float) Math.exp(-dt * 8);
        swayYaw *= back;
        swayPitch *= back;
    }
}
