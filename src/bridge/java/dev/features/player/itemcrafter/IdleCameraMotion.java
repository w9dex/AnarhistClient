package dev.features.player.itemcrafter;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

public final class IdleCameraMotion {
   private static final long ЬЛ = 450L;
   private static final long Ь_ = 1600L;
   private static final long Ьм = 350L;
   private static final long ЬШ = 2200L;
   private static final long Ьд = 300L;
   private static final Minecraft minecraft = Minecraft.getInstance();
   private static final Map<String, IdleCameraMotion> statesByOwner = Collections.synchronizedMap(new HashMap<>());
   private boolean initialized;
   private float baseYaw;
   private float basePitch;
   private float fromYaw;
   private float fromPitch;
   private float targetYaw;
   private float targetPitch;
   private long startMillis;
   private long durationMillis;
   private long nextMovementMillis;
   private long lastUpdateMillis;
   private float lastYaw;
   private float lastPitch;
   private boolean calm;
   private static final long NANOS_PER_MILLISECOND = 1000000L;
   private static final long INACTIVITY_RESET_MS = 300L;
   private static final float MANUAL_YAW_THRESHOLD = 0.01F;
   private static final float MANUAL_PITCH_THRESHOLD = 0.01F;
   private static final float SMOOTHSTEP_FACTOR = 3.0F;
   private static final float MIN_PITCH = -89.0F;
   private static final float MAX_PITCH = 89.0F;
   private static final long MIN_DURATION_MS = 450L;
   private static final long MAX_DURATION_EXCLUSIVE_MS = 1601L;
   private static final float OFFSET_RANGE = 9.0F;
   private static final float NEGATIVE_BASE_LIMIT = 10.0F;
   private static final float POSITIVE_BASE_LIMIT = 10.0F;
   private static final long MIN_PAUSE_MS = 350L;
   private static final long MAX_PAUSE_EXCLUSIVE_MS = 2201L;
   private static final long CALM_MIN_DURATION_MS = 1500L;
   private static final long CALM_MAX_DURATION_EXCLUSIVE_MS = 3001L;
   private static final long CALM_MIN_PAUSE_MS = 3000L;
   private static final long CALM_MAX_PAUSE_EXCLUSIVE_MS = 8001L;
   private static final float CALM_YAW_RANGE = 4.0F;
   private static final float CALM_PITCH_RANGE = 1.2F;

   private void chooseTarget(long nowMillis) {
      ThreadLocalRandom random = ThreadLocalRandom.current();
      this.targetYaw = this.calm ? this.baseYaw + (random.nextFloat() * 2.0F - 1.0F) * CALM_YAW_RANGE
         : randomOffset(random, this.fromYaw, this.baseYaw);
      this.targetPitch = this.calm ? Mth.clamp(this.basePitch + (random.nextFloat() * 2.0F - 1.0F) * CALM_PITCH_RANGE, MIN_PITCH, MAX_PITCH)
         : randomOffset(random, this.fromPitch, this.basePitch);
      this.startMillis = nowMillis + (this.nextMovementMillis - nowMillis);
      this.durationMillis = this.calm ? random.nextLong(CALM_MIN_DURATION_MS, CALM_MAX_DURATION_EXCLUSIVE_MS)
         : random.nextLong(MIN_DURATION_MS, MAX_DURATION_EXCLUSIVE_MS);
   }

   private long pauseDuration() {
      return this.calm ? ThreadLocalRandom.current().nextLong(CALM_MIN_PAUSE_MS, CALM_MAX_PAUSE_EXCLUSIVE_MS)
         : ThreadLocalRandom.current().nextLong(MIN_PAUSE_MS, MAX_PAUSE_EXCLUSIVE_MS);
   }

   private static long monotonicMillis() {
      return System.nanoTime() / NANOS_PER_MILLISECOND;
   }

   public static IdleCameraMotion forOwner(String ownerKey) {
      return statesByOwner.computeIfAbsent(ownerKey == null ? "" : ownerKey, ownerKeyForMotion -> new IdleCameraMotion());
   }

   private static float randomOffset(ThreadLocalRandom random, float from, float base) {
      float offset = 1.0F + random.nextFloat() * OFFSET_RANGE;
      float candidate = from
         + (random.nextBoolean() ? offset : -offset);
      return Mth.clamp(candidate, base - NEGATIVE_BASE_LIMIT, base + POSITIVE_BASE_LIMIT);
   }

   public void update(boolean enabled) {
      this.update(enabled, false);
   }

   public void updateCalm(boolean enabled) {
      this.update(enabled, true);
   }

   private void update(boolean enabled, boolean calm) {
      if (this.calm != calm) this.initialized = false;
      this.calm = calm;
      if (minecraft.player != null && enabled) {
         long nowMillis = monotonicMillis();
         if (this.initialized && nowMillis - this.lastUpdateMillis > INACTIVITY_RESET_MS) {
            this.initialized = false;
         }

         if (this.initialized && (Math.abs(Mth.wrapDegrees(minecraft.player.getYRot() - this.lastYaw)) > MANUAL_YAW_THRESHOLD || Math.abs(minecraft.player.getXRot() - this.lastPitch) > MANUAL_PITCH_THRESHOLD)) {
            this.initialized = false;
         }

         this.lastUpdateMillis = nowMillis;
         if (!this.initialized) {
            this.initialized = true;
            this.baseYaw = minecraft.player.getYRot();
            this.basePitch = minecraft.player.getXRot();
            this.fromYaw = this.targetYaw = this.baseYaw;
            this.fromPitch = this.targetPitch = this.basePitch;
            this.lastYaw = this.baseYaw;
            this.lastPitch = this.basePitch;
            this.nextMovementMillis = nowMillis + pauseDuration();
            this.chooseTarget(nowMillis);
         } else if (nowMillis >= this.nextMovementMillis) {
            float progress = this.durationMillis <= 0L ? 1.0F : Math.min(1.0F, (float)(nowMillis - this.startMillis) / (float)this.durationMillis);
            float easedProgress = this.calm
               ? progress * progress * progress * (progress * (progress * 6.0F - 15.0F) + 10.0F)
               : progress * progress * (SMOOTHSTEP_FACTOR - 2.0F * progress);
            this.lastYaw = this.fromYaw + (this.targetYaw - this.fromYaw) * easedProgress;
            this.lastPitch = Mth.clamp(this.fromPitch + (this.targetPitch - this.fromPitch) * easedProgress, MIN_PITCH, MAX_PITCH);
            minecraft.player.setYRot(this.lastYaw);
            minecraft.player.setXRot(this.lastPitch);
            if (!(progress < 1.0F)) {
               this.fromYaw = this.targetYaw;
               this.fromPitch = this.targetPitch;
               this.nextMovementMillis = nowMillis + pauseDuration();
               this.chooseTarget(nowMillis);
            }
         }
      } else {
         this.initialized = false;
      }
   }
}
