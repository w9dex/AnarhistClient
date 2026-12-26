package dev.features.visuals.self;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.boot.Ruhtles;
import dev.core.module.Category;
import dev.core.module.Module;
import dev.core.module.setting.BooleanSetting;
import dev.core.module.setting.NumberSetting;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;

/** Your best weapon and your bow hang crossed on your back while they are not in your hands. */
public class BackItem extends Module {
    private final BooleanSetting weapon = add(new BooleanSetting("Weapon", "Your best sword, axe, spear, mace or trident", true));
    private final BooleanSetting ranged = add(new BooleanSetting("Ranged", "Your bow or crossbow", true));
    private final BooleanSetting sway = add(new BooleanSetting("Sway", "The items swing a little as you walk", true));
    private final NumberSetting scale = add(new NumberSetting("Scale", "", 1, 0.5, 1.6, 0.05));

    public BackItem() {
        super("BackItem", "Your weapon and bow hang crossed on your back while you are not holding them", Category.RENDER);
    }

    @SuppressWarnings("unchecked")
    public static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
            if (renderer instanceof AvatarRenderer<?> avatar) {
                helper.register(new Layer((RenderLayerParent<AvatarRenderState, PlayerModel>) (Object) avatar));
            }
        });
    }

    private static int weaponScore(ItemStack stack) {
        if (stack.is(Items.MACE)) return 50;
        if (stack.is(Items.NETHERITE_SWORD)) return 46;
        if (stack.is(Items.DIAMOND_SWORD)) return 44;
        if (stack.is(ItemTags.SWORDS)) return 40;
        if (stack.is(Items.TRIDENT)) return 36;
        if (stack.is(ItemTags.SPEARS)) return 34;
        if (stack.is(ItemTags.AXES)) return 30;
        return 0;
    }

    private static boolean isRanged(ItemStack stack) {
        return stack.is(Items.BOW) || stack.is(Items.CROSSBOW);
    }

    /** The items to hang, picked from the hotbar, skipping what is in your hands. */
    ItemStack[] pick(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        ItemStack best = ItemStack.EMPTY;
        ItemStack bow = ItemStack.EMPTY;
        int bestScore = 0;
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.isEmpty() || stack == main || stack == off) continue;
            int score = weaponScore(stack);
            if (weapon.isEnabled() && score > bestScore) {
                bestScore = score;
                best = stack;
            }
            if (ranged.isEnabled() && bow.isEmpty() && isRanged(stack)) bow = stack;
        }
        return new ItemStack[] { best, bow };
    }

    private static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
        private final ItemStackRenderState first = new ItemStackRenderState();
        private final ItemStackRenderState second = new ItemStackRenderState();

        private Layer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
            super(parent);
        }

        @Override
        public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
            Minecraft mc = Minecraft.getInstance();
            LocalPlayer player = mc.player;
            if (player == null || mc.level == null || state.id != player.getId() || state.isInvisible || state.isSpectator) return;
            BackItem module = Ruhtles.MODULES.get(BackItem.class);
            if (!module.isEnabled()) return;
            ItemStack[] items = module.pick(player);
            float scale = module.scale.getFloat();
            float swing = module.sway.isEnabled() ? (float) Math.sin(state.walkAnimationPos * 0.6662f) * state.walkAnimationSpeed * 6 : 0;
            if (!items[0].isEmpty()) {
                mc.getItemModelResolver().updateForTopItem(first, items[0], ItemDisplayContext.FIXED, mc.level, player, 1);
                draw(poseStack, collector, lightCoords, first, 1, scale, swing);
            }
            if (!items[1].isEmpty()) {
                mc.getItemModelResolver().updateForTopItem(second, items[1], ItemDisplayContext.FIXED, mc.level, player, 2);
                draw(poseStack, collector, lightCoords, second, -1, scale, -swing);
            }
        }

        /** Puts one item on the back, leaning to one side so two of them cross. */
        private void draw(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, ItemStackRenderState item, int side, float scale, float swing) {
            poseStack.pushPose();
            getParentModel().body.translateAndRotate(poseStack);
            // model space: y points down, +z is behind the body
            poseStack.translate(0, 0.38, 0.17 + (side < 0 ? 0.035 : 0));
            poseStack.mulPose(new Matrix4f().rotationZ((float) Math.toRadians(side * 42 + swing)));
            poseStack.mulPose(new Matrix4f().rotationY((float) Math.PI));
            poseStack.scale(0.62f * scale, -0.62f * scale, -0.62f * scale);
            item.submit(poseStack, collector, lightCoords, OverlayTexture.NO_OVERLAY, 0);
            poseStack.popPose();
        }
    }
}
