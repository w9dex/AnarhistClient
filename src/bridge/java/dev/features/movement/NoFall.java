package dev.features.movement;

import dev.core.event.game.GameLeftEvent;
import dev.core.event.game.TickEvent;
import dev.core.event.game.WorldChangeEvent;
import dev.core.event.packet.PacketEvent;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.ModeSetting;
import dev.core.module.setting.NumberSetting;
import dev.core.event.bus.EventHandler;
import dev.game.net.GameTimer;
import dev.game.world.Ground;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

public class NoFall extends Module {
    private final ModeSetting mode = add(new ModeSetting("Mode", "Packet: a second ground packet right after the landing, for SpookyTime. Timer: a timer flag just above the ground",
        "Packet", List.of("Packet", "Timer")));
    private final NumberSetting minDamage = add(new NumberSetting("Min Damage", "Only falls that would take at least this much health, in half hearts", 1, 1, 10, 1));
    private final BooleanSetting lockJump = add(new BooleanSetting("Lock Jump", "Hold jumping until the setback is in, a jump before it lands on the old fall", true));
    private final NumberSetting trigger = add(new NumberSetting("Trigger", "How close to the ground the timer kicks in, in blocks", 2, 0.5, 6, 0.25));
    private final NumberSetting speed = add(new NumberSetting("Timer", "How fast the game runs while it kicks in. Higher flags the timer check sooner", 4, 1.5, 10, 0.5));
    private final NumberSetting maxTicks = add(new NumberSetting("Max Ticks", "Longest the timer is pushed, in game ticks", 6, 1, 20, 1));
    private final BooleanSetting predict = add(new BooleanSetting("Predict", "Start earlier on a fast fall, so the setback comes before the ground", true));

    private static NoFall instance;

    private volatile boolean awaiting;
    private volatile long sentAt;
    private volatile int settleTicks;
    private volatile boolean spent;
    private boolean lastOnGround = true;
    private double packetFall;
    private double lastPacketY = Double.NaN;
    private int groundTicks;
    private boolean sendingOwn;

    private boolean timerActive;
    private int timerTicks;

    public NoFall() {
        super("NoFall", "No fall damage: a second ground packet on landing, or a timer flag above the ground", Category.MOVEMENT);
        trigger.visibleWhen(() -> mode.is("Timer"));
        speed.visibleWhen(() -> mode.is("Timer"));
        maxTicks.visibleWhen(() -> mode.is("Timer"));
        predict.visibleWhen(() -> mode.is("Timer"));
        lockJump.visibleWhen(() -> mode.is("Packet"));
        instance = this;
    }

    @Override
    protected void onEnable() {
        reset();
    }

    @Override
    protected void onDisable() {
        reset();
    }

    private void reset() {
        awaiting = false;
        settleTicks = 0;
        spent = false;
        lastOnGround = true;
        packetFall = 0;
        lastPacketY = Double.NaN;
        groundTicks = 0;
        stopTimer();
    }

    public static Input filterInput(Input input) {
        NoFall module = instance;
        if (module == null || !module.isEnabled() || !module.mode.is("Packet") || !module.lockJump.isEnabled() || !input.jump()) return input;
        if (!module.awaiting && module.settleTicks <= 0) return input;
        return new Input(input.forward(), input.backward(), input.left(), input.right(), false, input.shift(), input.sprint());
    }

    private static boolean exempt(LocalPlayer player) {
        return player.getAbilities().flying || player.getAbilities().instabuild || player.getAbilities().invulnerable || player.isSpectator()
            || player.isFallFlying() || player.isPassenger() || player.isInWater() || player.isInLava() || player.onClimbable()
            || player.hasEffect(MobEffects.SLOW_FALLING) || player.hasEffect(MobEffects.LEVITATION);
    }

    private static int damage(LocalPlayer player, double fall) {
        BlockState below = landingBlock(player);
        float modifier = 1;
        if (below != null) {
            if (below.is(Blocks.WATER) || below.is(Blocks.POWDER_SNOW) || below.is(Blocks.SLIME_BLOCK) || below.is(Blocks.COBWEB)
                || !below.getFluidState().isEmpty() || below.is(BlockTags.CLIMBABLE)) return 0;
            if (below.is(Blocks.HAY_BLOCK) || below.is(Blocks.HONEY_BLOCK)) modifier = 0.2f;
            else if (below.getBlock() instanceof BedBlock) modifier = 0.5f;
        }
        double power = fall + 1.0E-6 - player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
        return (int) Math.floor(power * modifier * player.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER));
    }

    private static BlockState landingBlock(LocalPlayer player) {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        BlockPos.MutableBlockPos pos = BlockPos.containing(player.getX(), player.getY() - 0.2, player.getZ()).mutable();
        for (int i = 0; i < 6; i++) {
            BlockState state = level.getBlockState(pos);
            if (!state.getCollisionShape(level, pos).isEmpty() || !state.getFluidState().isEmpty() || state.is(Blocks.COBWEB) || state.is(Blocks.POWDER_SNOW)) {
                return state;
            }
            pos.move(0, -1, 0);
        }
        return null;
    }

    private static long setbackWait() {
        Minecraft mc = Minecraft.getInstance();
        int ping = 0;
        if (mc.getConnection() != null && mc.player != null) {
            PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (info != null) ping = info.getLatency();
        }
        return Math.clamp(ping * 2L + 150, 300, 1500);
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            reset();
            return;
        }
        if (settleTicks > 0) settleTicks--;
        if (awaiting && System.currentTimeMillis() - sentAt > setbackWait()) awaiting = false;
        groundTicks = player.onGround() ? groundTicks + 1 : 0;
        if (groundTicks >= 2 && !awaiting) spent = false;

        if (mode.is("Timer")) tickTimer(player);
        else stopTimer();
    }

    private void tickTimer(LocalPlayer player) {
        if (timerActive) {
            if (player.onGround() || player.isInWater() || ++timerTicks > maxTicks.get()) stopTimer();
            return;
        }
        if (player.onGround() || exempt(player)) return;
        double fallSpeed = -player.getDeltaMovement().y;
        if (fallSpeed <= 0.1) return;
        double ground = Ground.distanceDown(8);
        if (ground == Double.MAX_VALUE || damage(player, player.fallDistance + ground) < minDamage.get()) return;
        double reach = predict.isEnabled() ? Math.max(trigger.get(), fallSpeed * 2) : trigger.get();
        if (ground > reach) return;
        timerActive = true;
        timerTicks = 0;
        GameTimer.set(speed.get().floatValue());
    }

    private void stopTimer() {
        if (timerActive) GameTimer.reset();
        timerActive = false;
        timerTicks = 0;
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (sendingOwn || !mode.is("Packet") || !(event.packet instanceof ServerboundMovePlayerPacket move)) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.getConnection() == null) return;

        boolean onGround = move.isOnGround();
        boolean landing = onGround && !lastOnGround;
        lastOnGround = onGround;

        double fall = packetFall;
        if (move.hasPosition()) {
            double y = move.getY(lastPacketY);
            if (!Double.isNaN(lastPacketY) && y < lastPacketY && !player.isInWater()) fall += lastPacketY - y;
            lastPacketY = y;
        }
        packetFall = onGround || player.isInWater() ? 0 : fall;

        if (!landing || !move.hasPosition() || spent || awaiting || exempt(player)) return;
        if (damage(player, fall) < minDamage.get()) return;

        spent = true;
        awaiting = true;
        sentAt = System.currentTimeMillis();
        sendingOwn = true;
        try {
            mc.getConnection().send(new ServerboundMovePlayerPacket.StatusOnly(true, move.horizontalCollision()));
        } finally {
            sendingOwn = false;
        }
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        Object packet = event.packet;
        if (packet instanceof ClientboundLoginPacket || packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundDisconnectPacket) {
            Minecraft.getInstance().execute(this::reset);
            return;
        }
        if (!(packet instanceof ClientboundPlayerPositionPacket)) return;
        Minecraft.getInstance().execute(() -> lastPacketY = Double.NaN);
        if (awaiting) {
            awaiting = false;
            settleTicks = 2;
        }
        if (timerActive) Minecraft.getInstance().execute(this::stopTimer);
    }

    @EventHandler
    private void onWorldChange(WorldChangeEvent event) {
        reset();
    }

    @EventHandler
    private void onLeft(GameLeftEvent event) {
        reset();
    }
}
