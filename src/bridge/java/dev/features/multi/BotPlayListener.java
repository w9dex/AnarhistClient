package dev.features.multi;

import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.world.entity.PositionMoveRotation;

final class BotPlayListener implements ClientGamePacketListener {
    private final BotConnection bot;
    private final Connection connection;

    BotPlayListener(BotConnection bot, Connection connection) {
        this.bot = bot;
        this.connection = connection;
    }

    // ── Important handlers ──

    @Override public void handleLogin(ClientboundLoginPacket p) {
        bot.onGameLogin(p.playerId());
        connection.send(new ServerboundClientInformationPacket(
            net.minecraft.server.level.ClientInformation.createDefault()));
    }

    @Override public void handleMovePlayer(ClientboundPlayerPositionPacket p) {
        PositionMoveRotation change = p.change();
        bot.onPosition(p.id(), change.position().x, change.position().y, change.position().z,
            (float) change.yRot(), (float) change.xRot());
    }

    @Override public void handleSetHealth(ClientboundSetHealthPacket p) {
        bot.onHealth(p.getHealth(), p.getFood());
    }

    @Override public void handleContainerSetSlot(ClientboundContainerSetSlotPacket p) {
        if (p.getContainerId() == 0 && p.getSlot() >= 36 && p.getSlot() <= 44) {
            bot.hotbar[p.getSlot() - 36] = p.getItem();
        }
    }

    @Override public void handleKeepAlive(ClientboundKeepAlivePacket p) {
        bot.onKeepAlive(p.getId());
    }

    @Override public void handlePing(ClientboundPingPacket p) {
        connection.send(new ServerboundPongPacket(p.getId()));
    }

    @Override public void handleDisconnect(ClientboundDisconnectPacket p) {
        bot.onDisconnect(p.reason().getString());
    }

    @Override public void handleRespawn(ClientboundRespawnPacket p) {
        bot.health = 20;
        bot.food = 20;
    }

    @Override public void handleChunkBatchFinished(ClientboundChunkBatchFinishedPacket p) {
        connection.send(new ServerboundChunkBatchReceivedPacket(20.0f));
    }

    @Override public void handleResourcePackPush(ClientboundResourcePackPushPacket p) {
        connection.send(new ServerboundResourcePackPacket(p.id(), ServerboundResourcePackPacket.Action.ACCEPTED));
        connection.send(new ServerboundResourcePackPacket(p.id(), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
    }

    @Override public void handleConfigurationStart(ClientboundStartConfigurationPacket p) {
        connection.send(ServerboundConfigurationAcknowledgedPacket.INSTANCE);
        connection.setupInboundProtocol(
            net.minecraft.network.protocol.configuration.ConfigurationProtocols.CLIENTBOUND_TEMPLATE.bind(
                net.minecraft.network.FriendlyByteBuf::new),
            new BotConfigurationListener(bot, connection)
        );
        bot.state = BotConnection.State.CONFIGURATION;
    }

    @Override public void handlePlayerCombatKill(ClientboundPlayerCombatKillPacket p) {
        if (p.playerId() == bot.entityId) {
            connection.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        }
    }

    // ── Common packet stubs ──

    @Override public void handleCustomPayload(ClientboundCustomPayloadPacket p) { }
    @Override public void handleResourcePackPop(ClientboundResourcePackPopPacket p) { }
    @Override public void handlePostEffects(ClientboundPostEffectsPacket p) { }
    @Override public void handleUpdateTags(ClientboundUpdateTagsPacket p) { }
    @Override public void handleStoreCookie(ClientboundStoreCookiePacket p) { }
    @Override public void handleTransfer(ClientboundTransferPacket p) { bot.onDisconnect("Transfer"); }
    @Override public void handleCustomReportDetails(ClientboundCustomReportDetailsPacket p) { }
    @Override public void handleServerLinks(ClientboundServerLinksPacket p) { }
    @Override public void handleClearDialog(ClientboundClearDialogPacket p) { }
    @Override public void handleShowDialog(ClientboundShowDialogPacket p) { }
    @Override public void handleRequestCookie(ClientboundCookieRequestPacket p) {
        connection.send(new net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket(p.key(), null));
    }
    @Override public void handlePongResponse(ClientboundPongResponsePacket p) { }

    // ── Game packet stubs ──

    @Override public void handleAddEntity(ClientboundAddEntityPacket p) { }
    @Override public void handleAddObjective(ClientboundSetObjectivePacket p) { }
    @Override public void handleAnimate(ClientboundAnimatePacket p) { }
    @Override public void handleHurtAnimation(ClientboundHurtAnimationPacket p) { }
    @Override public void handleSwingAnimation(ClientboundSwingAnimationPacket p) { }
    @Override public void handleAwardStats(ClientboundAwardStatsPacket p) { }
    @Override public void handleRecipeBookAdd(ClientboundRecipeBookAddPacket p) { }
    @Override public void handleRecipeBookRemove(ClientboundRecipeBookRemovePacket p) { }
    @Override public void handleRecipeBookSettings(ClientboundRecipeBookSettingsPacket p) { }
    @Override public void handleBlockDestruction(ClientboundBlockDestructionPacket p) { }
    @Override public void handleOpenSignEditor(ClientboundOpenSignEditorPacket p) { }
    @Override public void handleBlockEntityData(ClientboundBlockEntityDataPacket p) { }
    @Override public void handleBlockEvent(ClientboundBlockEventPacket p) { }
    @Override public void handleBlockUpdate(ClientboundBlockUpdatePacket p) { }
    @Override public void handleSystemChat(ClientboundSystemChatPacket p) { }
    @Override public void handlePlayerChat(ClientboundPlayerChatPacket p) { }
    @Override public void handleDisguisedChat(ClientboundDisguisedChatPacket p) { }
    @Override public void handleDeleteChat(ClientboundDeleteChatPacket p) { }
    @Override public void handleChunkBlocksUpdate(ClientboundSectionBlocksUpdatePacket p) { }
    @Override public void handleMapItemData(ClientboundMapItemDataPacket p) { }
    @Override public void handleContainerClose(ClientboundContainerClosePacket p) { }
    @Override public void handleContainerContent(ClientboundContainerSetContentPacket p) { }
    @Override public void handleMountScreenOpen(ClientboundMountScreenOpenPacket p) { }
    @Override public void handleContainerSetData(ClientboundContainerSetDataPacket p) { }
    @Override public void handleEntityEvent(ClientboundEntityEventPacket p) { }
    @Override public void handleEntityLinkPacket(ClientboundSetEntityLinkPacket p) { }
    @Override public void handleSetEntityPassengersPacket(ClientboundSetPassengersPacket p) { }
    @Override public void handleAddTransientBlockPacket(ClientboundAddTransientBlockPacket p) { }
    @Override public void handleExplosion(ClientboundExplodePacket p) { }
    @Override public void handleGameEvent(ClientboundGameEventPacket p) { }
    @Override public void handleLevelChunkWithLight(ClientboundLevelChunkWithLightPacket p) { }
    @Override public void handleChunksBiomes(ClientboundChunksBiomesPacket p) { }
    @Override public void handleForgetLevelChunk(ClientboundForgetLevelChunkPacket p) { }
    @Override public void handleLevelEvent(ClientboundLevelEventPacket p) { }
    @Override public void handleMoveEntity(ClientboundMoveEntityPacket p) { }
    @Override public void handleMinecartAlongTrack(ClientboundMoveMinecartPacket p) { }
    @Override public void handleRotatePlayer(ClientboundPlayerRotationPacket p) { }
    @Override public void handleParticleEvent(ClientboundLevelParticlesPacket p) { }
    @Override public void handlePlayerAbilities(ClientboundPlayerAbilitiesPacket p) { }
    @Override public void handleGameRuleValues(ClientboundGameRuleValuesPacket p) { }
    @Override public void handlePlayerInfoRemove(ClientboundPlayerInfoRemovePacket p) { }
    @Override public void handlePlayerInfoUpdate(ClientboundPlayerInfoUpdatePacket p) { }
    @Override public void handleRemoveEntities(ClientboundRemoveEntitiesPacket p) { }
    @Override public void handleRemoveMobEffect(ClientboundRemoveMobEffectPacket p) { }
    @Override public void handleRotateMob(ClientboundRotateHeadPacket p) { }
    @Override public void handleSetHeldSlot(ClientboundSetHeldSlotPacket p) { }
    @Override public void handleSetDisplayObjective(ClientboundSetDisplayObjectivePacket p) { }
    @Override public void handleSetEntityData(ClientboundSetEntityDataPacket p) { }
    @Override public void handleSetEntityMotion(ClientboundSetEntityMotionPacket p) { }
    @Override public void handleSetEquipment(ClientboundSetEquipmentPacket p) { }
    @Override public void handleSetExperience(ClientboundSetExperiencePacket p) { }
    @Override public void handleSetPlayerTeamPacket(ClientboundSetPlayerTeamPacket p) { }
    @Override public void handleSetScore(ClientboundSetScorePacket p) { }
    @Override public void handleResetScore(ClientboundResetScorePacket p) { }
    @Override public void handleSetSpawn(ClientboundSetDefaultSpawnPositionPacket p) { }
    @Override public void handleSetTime(ClientboundSetTimePacket p) { }
    @Override public void handleSoundEvent(ClientboundSoundPacket p) { }
    @Override public void handleSoundEntityEvent(ClientboundSoundEntityPacket p) { }
    @Override public void handleTakeItemEntity(ClientboundTakeItemEntityPacket p) { }
    @Override public void handleEntityPositionSync(ClientboundEntityPositionSyncPacket p) { }
    @Override public void handleTeleportEntity(ClientboundTeleportEntityPacket p) { }
    @Override public void handleTickingState(ClientboundTickingStatePacket p) { }
    @Override public void handleTickingStep(ClientboundTickingStepPacket p) { }
    @Override public void handleUpdateAttributes(ClientboundUpdateAttributesPacket p) { }
    @Override public void handleUpdateMobEffect(ClientboundUpdateMobEffectPacket p) { }
    @Override public void handlePlayerCombatEnd(ClientboundPlayerCombatEndPacket p) { }
    @Override public void handlePlayerCombatEnter(ClientboundPlayerCombatEnterPacket p) { }
    @Override public void handleChangeDifficulty(ClientboundChangeDifficultyPacket p) { }
    @Override public void handleSetCamera(ClientboundSetCameraPacket p) { }
    @Override public void handleInitializeBorder(ClientboundInitializeBorderPacket p) { }
    @Override public void handleSetBorderLerpSize(ClientboundSetBorderLerpSizePacket p) { }
    @Override public void handleSetBorderSize(ClientboundSetBorderSizePacket p) { }
    @Override public void handleSetBorderWarningDelay(ClientboundSetBorderWarningDelayPacket p) { }
    @Override public void handleSetBorderWarningDistance(ClientboundSetBorderWarningDistancePacket p) { }
    @Override public void handleSetBorderCenter(ClientboundSetBorderCenterPacket p) { }
    @Override public void handleTabListCustomisation(ClientboundTabListPacket p) { }
    @Override public void handleBossUpdate(ClientboundBossEventPacket p) { }
    @Override public void handleItemCooldown(ClientboundCooldownPacket p) { }
    @Override public void handleMoveVehicle(ClientboundMoveVehiclePacket p) { }
    @Override public void handleUpdateAdvancementsPacket(ClientboundUpdateAdvancementsPacket p) { }
    @Override public void handleSelectAdvancementsTab(ClientboundSelectAdvancementsTabPacket p) { }
    @Override public void handlePlaceRecipe(ClientboundPlaceGhostRecipePacket p) { }
    @Override public void handleCommands(ClientboundCommandsPacket p) { }
    @Override public void handleStopSoundEvent(ClientboundStopSoundPacket p) { }
    @Override public void handleCommandSuggestions(ClientboundCommandSuggestionsPacket p) { }
    @Override public void handleUpdateRecipes(ClientboundUpdateRecipesPacket p) { }
    @Override public void handleLookAt(ClientboundPlayerLookAtPacket p) { }
    @Override public void handleTagQueryPacket(ClientboundTagQueryPacket p) { }
    @Override public void handleLightUpdatePacket(ClientboundLightUpdatePacket p) { }
    @Override public void handleOpenBook(ClientboundOpenBookPacket p) { }
    @Override public void handleOpenScreen(ClientboundOpenScreenPacket p) { }
    @Override public void handleMerchantOffers(ClientboundMerchantOffersPacket p) { }
    @Override public void handleSetChunkCacheRadius(ClientboundSetChunkCacheRadiusPacket p) { }
    @Override public void handleSetSimulationDistance(ClientboundSetSimulationDistancePacket p) { }
    @Override public void handleSetChunkCacheCenter(ClientboundSetChunkCacheCenterPacket p) { }
    @Override public void handleBlockChangedAck(ClientboundBlockChangedAckPacket p) { }
    @Override public void setActionBarText(ClientboundSetActionBarTextPacket p) { }
    @Override public void setSubtitleText(ClientboundSetSubtitleTextPacket p) { }
    @Override public void setTitleText(ClientboundSetTitleTextPacket p) { }
    @Override public void setTitlesAnimation(ClientboundSetTitlesAnimationPacket p) { }
    @Override public void handleTitlesClear(ClientboundClearTitlesPacket p) { }
    @Override public void handleServerData(ClientboundServerDataPacket p) { }
    @Override public void handleCustomChatCompletions(ClientboundCustomChatCompletionsPacket p) { }
    @Override public void handleBundlePacket(ClientboundBundlePacket p) { }
    @Override public void handleDamageEvent(ClientboundDamageEventPacket p) { }
    @Override public void handleChunkBatchStart(ClientboundChunkBatchStartPacket p) { }
    @Override public void handleDebugSample(ClientboundDebugSamplePacket p) { }
    @Override public void handleProjectilePowerPacket(ClientboundProjectilePowerPacket p) { }
    @Override public void handleSetCursorItem(ClientboundSetCursorItemPacket p) { }
    @Override public void handleSetPlayerInventory(ClientboundSetPlayerInventoryPacket p) { }
    @Override public void handleTestInstanceBlockStatus(ClientboundTestInstanceBlockStatus p) { }
    @Override public void handleWaypoint(ClientboundTrackedWaypointPacket p) { }
    @Override public void handleDebugChunkValue(ClientboundDebugChunkValuePacket p) { }
    @Override public void handleDebugBlockValue(ClientboundDebugBlockValuePacket p) { }
    @Override public void handleDebugEntityValue(ClientboundDebugEntityValuePacket p) { }
    @Override public void handleDebugEvent(ClientboundDebugEventPacket p) { }
    @Override public void handleGameTestHighlightPos(ClientboundGameTestHighlightPosPacket p) { }
    @Override public void handleLowDiskSpaceWarning(ClientboundLowDiskSpaceWarningPacket p) { }

    // ── Lifecycle ──

    @Override
    public void onDisconnect(DisconnectionDetails details) {
        if (bot.state() != BotConnection.State.DISCONNECTED) {
            bot.onDisconnect(details.reason().getString());
        }
    }

    @Override
    public boolean isAcceptingMessages() {
        return connection.isConnected();
    }

    @Override
    public void fillListenerSpecificCrashDetails(CrashReport report, CrashReportCategory category) {
        category.setDetail("Bot", bot.name);
    }
}
