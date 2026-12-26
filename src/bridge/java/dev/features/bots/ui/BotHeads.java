package dev.features.bots.ui;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

final class BotHeads {
    private static final Map<String, Head> HEADS = new ConcurrentHashMap<>();

    private record Head(PlayerSkin fallback, CompletableFuture<Optional<PlayerSkin>> skin) {
        Identifier texture() {
            return skin.getNow(Optional.empty()).orElse(fallback).body().texturePath();
        }
    }

    private BotHeads() {
    }

    static Identifier texture(String nickname) {
        return HEADS.computeIfAbsent(nickname.toLowerCase(Locale.ROOT), key -> lookup(nickname)).texture();
    }

    private static Head lookup(String nickname) {
        Minecraft mc = Minecraft.getInstance();
        GameProfile offline = UUIDUtil.createOfflineProfile(nickname);
        CompletableFuture<Optional<PlayerSkin>> skin = CompletableFuture
            .supplyAsync(() -> mc.services().profileResolver().fetchByName(nickname), Util.nonCriticalIoPool())
            .thenComposeAsync(profile -> profile.map(found -> mc.getSkinManager().get(found)).orElseGet(() -> CompletableFuture.completedFuture(Optional.empty())), mc)
            .exceptionally(error -> Optional.empty());
        return new Head(DefaultPlayerSkin.get(offline), skin);
    }
}
