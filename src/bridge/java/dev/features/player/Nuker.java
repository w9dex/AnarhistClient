package dev.features.player;

import dev.core.event.bus.EventHandler;
import dev.core.event.game.KeyAction;
import dev.core.event.game.MouseButtonEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.render.WorldRenderEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ColorSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.MultiModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.game.inventory.FarmKit;
import dev.game.world.BlockAim;
import dev.gfx.world.JapanFx;
import dev.gfx.world.World3D;
import dev.lib.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class Nuker extends Module {
    private static final int PRIORITY = 50;

    private final NumberSetting radius = add(new NumberSetting("Radius", "How far around you blocks get broken", 4, 1, 6, 0.5));
    private final ModeSetting filter = add(new ModeSetting("Filter", "All: every block. Selected: only the kind of block you last hit. Whitelist: only the groups picked below",
        "All", List.of("All", "Selected", "Whitelist")));
    private final MultiModeSetting groups = add(new MultiModeSetting("Whitelist", "Which groups of blocks to break",
        List.of("Ores", "Crops", "Logs", "Leaves", "Plants", "Sand And Gravel"), "Ores").visibleWhen(() -> filter.is("Whitelist")));
    private final BooleanSetting matureOnly = add(new BooleanSetting("Mature Only", "Only fully grown crops", true)
        .visibleWhen(() -> filter.is("Whitelist") && groups.isEnabled("Crops")));
    private final BooleanSetting flatten = add(new BooleanSetting("Flatten", "Only blocks at or above your feet, so the floor stays", true));
    private final NumberSetting perTick = add(new NumberSetting("Per Tick", "How many instant blocks to break in one tick", 2, 1, 8, 1));
    private final NumberSetting delay = add(new NumberSetting("Delay", "Ticks to wait after a block breaks", 0, 0, 10, 1));
    private final BooleanSetting throughWalls = add(new BooleanSetting("Through Walls", "Also breaks blocks you can not see", false));
    private final BooleanSetting rotate = add(new BooleanSetting("Rotate", "Looks at the block it breaks", true));
    private final NumberSetting aimSpeed = add(new NumberSetting("Aim Speed", "How fast the look turns to the block, degrees per tick", 60, 10, 180, 5).visibleWhen(rotate::isEnabled));
    private final BooleanSetting highlight = add(new BooleanSetting("Highlight", "Shows the block being broken", true));
    private final ColorSetting color = add(new ColorSetting("Color", "", 0x40FFFFFF));

    private @Nullable BlockPos target;
    private @Nullable Block selected;
    private int cooldown;

    public Nuker() {
        super("Nuker", "Breaks blocks all around you", Category.PLAYER);
    }

    @Override
    protected void onDisable() {
        stopMining();
        target = null;
        cooldown = 0;
    }

    private void stopMining() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode != null && mc.gameMode.isDestroying()) mc.gameMode.stopDestroyBlock();
    }

    @EventHandler
    private void onMouse(MouseButtonEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.button != 0 || event.action != KeyAction.Press || mc.gui.screen() != null || mc.level == null) return;
        if (mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = mc.level.getBlockState(hit.getBlockPos());
            if (!state.isAir()) selected = state.getBlock();
        }
    }

    private boolean breakable(Minecraft mc, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getBlock() instanceof LiquidBlock || state.is(Blocks.BUBBLE_COLUMN)) return false;
        if (state.getDestroySpeed(mc.level, pos) < 0) return false;
        return switch (filter.get()) {
            case "Selected" -> selected != null && state.is(selected);
            case "Whitelist" -> whitelisted(state);
            default -> true;
        };
    }

    private boolean whitelisted(BlockState state) {
        if (groups.isEnabled("Ores") && (state.is(BlockTags.ORES) || state.is(Blocks.ANCIENT_DEBRIS))) return true;
        if (groups.isEnabled("Logs") && state.is(BlockTags.LOGS)) return true;
        if (groups.isEnabled("Leaves") && state.is(BlockTags.LEAVES)) return true;
        if (groups.isEnabled("Sand And Gravel") && (state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL))) return true;
        if (groups.isEnabled("Plants") && (state.is(BlockTags.FLOWERS) || state.is(BlockTags.REPLACEABLE) && state.getFluidState().isEmpty())) return true;
        if (groups.isEnabled("Crops")) {
            if (state.getBlock() instanceof CropBlock crop) return !matureOnly.isEnabled() || crop.isMaxAge(state);
            if (state.getBlock() instanceof NetherWartBlock) return !matureOnly.isEnabled() || state.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
            if (state.is(Blocks.MELON) || state.is(Blocks.PUMPKIN) || state.is(Blocks.SUGAR_CANE)) return true;
        }
        return false;
    }

    private boolean valid(Minecraft mc, LocalPlayer player, BlockPos pos) {
        Vec3 eyes = player.getEyePosition();
        double range = Math.min(radius.get(), player.blockInteractionRange());
        if (Vec3.atCenterOf(pos).distanceTo(eyes) > range) return false;
        if (flatten.isEnabled() && pos.getY() < player.getBlockY()) return false;
        if (!breakable(mc, pos, mc.level.getBlockState(pos))) return false;
        return throughWalls.isEnabled() || BlockAim.visiblePoint(pos, range + 0.5) != null;
    }

    private List<BlockPos> candidates(Minecraft mc, LocalPlayer player) {
        Vec3 eyes = player.getEyePosition();
        BlockPos center = BlockPos.containing(eyes);
        int r = (int) Math.ceil(radius.get());
        List<BlockPos> list = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            if (valid(mc, player, pos)) list.add(pos.immutable());
        }
        list.sort(Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).distanceToSqr(eyes)));
        return list;
    }

    private static Direction face(LocalPlayer player, BlockPos pos) {
        Vec3 d = player.getEyePosition().subtract(Vec3.atCenterOf(pos));
        return Direction.getApproximateNearest(d.x, d.y, d.z);
    }

    private void aim(LocalPlayer player, BlockPos pos) {
        if (!rotate.isEnabled()) return;
        Vec3 point = BlockAim.visiblePoint(pos, player.blockInteractionRange() + 1);
        BlockAim.aim(point != null ? point : Vec3.atCenterOf(pos), PRIORITY, aimSpeed.getFloat());
    }

    private boolean instant(Minecraft mc, LocalPlayer player, BlockPos pos, BlockState state) {
        return player.isCreative() || state.getDestroyProgress(player, mc.level, pos) >= 1;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.gameMode == null) return;
        if (mc.gui.screen() != null || !player.isAlive() || player.isSpectator() || player.isUsingItem()) {
            stopMining();
            target = null;
            return;
        }
        if (filter.is("Selected") && selected == null) {
            FarmKit.notice("nuker-selected", "Nuker", "Ударь по блоку, который нужно ломать", false);
            return;
        }
        if (cooldown > 0) {
            cooldown--;
            return;
        }

        if (target != null && !valid(mc, player, target)) {
            stopMining();
            target = null;
        }
        if (target != null) {
            mine(mc, player, target);
            return;
        }

        int broken = 0;
        for (BlockPos pos : candidates(mc, player)) {
            BlockState state = mc.level.getBlockState(pos);
            if (instant(mc, player, pos, state)) {
                if (broken == 0) aim(player, pos);
                mc.gameMode.startDestroyBlock(pos, face(player, pos));
                FarmKit.swing();
                if (++broken >= perTick.getInt() || rotate.isEnabled()) break;
            } else if (broken == 0) {
                target = pos;
                mine(mc, player, pos);
                return;
            }
        }
        if (broken > 0) rest();
    }

    private void mine(Minecraft mc, LocalPlayer player, BlockPos pos) {
        aim(player, pos);
        mc.gameMode.continueDestroyBlock(pos, face(player, pos));
        FarmKit.swing();
        if (mc.level.getBlockState(pos).isAir()) {
            target = null;
            rest();
        }
    }

    private void rest() {
        int base = delay.getInt();
        cooldown = base == 0 ? 0 : Math.max(0, base + ThreadLocalRandom.current().nextInt(-1, 2));
    }

    @EventHandler
    private void onWorld(WorldRenderEvent event) {
        if (!highlight.isEnabled() || target == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null) return;
        float progress = Math.max(0, mc.gameMode.getDestroyStage()) / 9f;
        double half = 0.2 + 0.3 * Math.min(1, progress);
        World3D.Mesh mesh = event.world.mesh(World3D.Layer.FILL);
        JapanFx.box(mesh, Vec3.atCenterOf(target), new Vec3(half, 0, 0), new Vec3(0, half, 0), new Vec3(0, 0, half),
            Color.multiplyAlpha(color.getColor(), 0.6f + 0.4f * progress));
        mesh.submit();
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        target = null;
        cooldown = 0;
    }
}
