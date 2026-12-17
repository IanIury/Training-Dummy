package org.ian.trainingdummy.platform.command

import com.mojang.brigadier.CommandDispatcher
import com.mojang.brigadier.arguments.BoolArgumentType
import com.mojang.brigadier.arguments.DoubleArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.suggestion.SuggestionProvider
import net.minecraft.ChatFormatting
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.network.chat.Component
import net.neoforged.neoforge.event.RegisterCommandsEvent
import org.ian.trainingdummy.platform.data.RankingSavedData
import org.ian.trainingdummy.platform.network.ModNetworking
import java.util.Locale

/**
 * Admin commands (OP permission level 2) for managing persistent server rankings:
 * - /trainingdummy rank clear
 * - /trainingdummy rank remove <player>
 * - /trainingdummy rank lock <true|false|toggle>
 * - /trainingdummy rank minDamage [<valor>]
 * - /trainingdummy rank allowEntities [<true|false>]
 */
object TrainingDummyCommands {

    private val PLAYER_SUGGESTIONS = SuggestionProvider<CommandSourceStack> { ctx, builder ->
        val src = ctx.source
        val suggestions = linkedSetOf<String>()
        src.server.playerNames.forEach { suggestions.add(it) }
        val snap = RankingSavedData.get(src.level).engine.exportAll()
        snap.singleHits.forEach { suggestions.add(it.playerName) }
        snap.dpsEntries.forEach { suggestions.add(it.playerName) }
        snap.tankEntries.forEach { suggestions.add(it.playerName) }
        SharedSuggestionProvider.suggest(suggestions, builder)
    }

    fun onRegisterCommands(event: RegisterCommandsEvent) {
        register(event.dispatcher)
    }

    private fun register(dispatcher: CommandDispatcher<CommandSourceStack>) {
        dispatcher.register(
            Commands.literal("trainingdummy")
                .requires { it.hasPermission(2) }
                .then(
                    Commands.literal("rank")
                        .then(
                            Commands.literal("clear")
                                .executes { ctx ->
                                    val level = ctx.source.level
                                    val data = RankingSavedData.get(level)
                                    data.clearAll()
                                    ModNetworking.broadcastRankingsRefresh(level)
                                    ctx.source.sendSuccess(
                                        {
                                            Component.translatable("commands.trainingdummy.rank.clear.success")
                                                .withStyle(ChatFormatting.YELLOW)
                                        },
                                        true
                                    )
                                    1
                                }
                        )
                        .then(
                            Commands.literal("remove")
                                .then(
                                    Commands.argument("player", StringArgumentType.greedyString())
                                        .suggests(PLAYER_SUGGESTIONS)
                                        .executes { ctx ->
                                            val target = StringArgumentType.getString(ctx, "player").trim()
                                            val level = ctx.source.level
                                            val data = RankingSavedData.get(level)
                                            val removed = data.removePlayer(target)
                                            if (removed > 0) {
                                                ModNetworking.broadcastRankingsRefresh(level)
                                                ctx.source.sendSuccess(
                                                    {
                                                        Component.translatable("commands.trainingdummy.rank.remove.success", removed, target)
                                                            .withStyle(ChatFormatting.GREEN)
                                                    },
                                                    true
                                                )
                                                removed
                                            } else {
                                                ctx.source.sendFailure(
                                                    Component.translatable("commands.trainingdummy.rank.remove.not_found", target)
                                                )
                                                0
                                            }
                                        }
                                )
                        )
                        .then(
                            Commands.literal("lock")
                                .then(
                                    Commands.literal("toggle")
                                        .executes { ctx ->
                                            val level = ctx.source.level
                                            val data = RankingSavedData.get(level)
                                            val next = data.setLocked(!data.isLocked)
                                            ModNetworking.broadcastRankingsRefresh(level)
                                            ctx.source.sendSuccess(
                                                {
                                                    if (next) {
                                                        Component.translatable("commands.trainingdummy.rank.lock.locked")
                                                            .withStyle(ChatFormatting.RED)
                                                    } else {
                                                        Component.translatable("commands.trainingdummy.rank.lock.unlocked")
                                                            .withStyle(ChatFormatting.GREEN)
                                                    }
                                                },
                                                true
                                            )
                                            1
                                        }
                                )
                                .then(
                                    Commands.argument("locked", BoolArgumentType.bool())
                                        .executes { ctx ->
                                            val locked = BoolArgumentType.getBool(ctx, "locked")
                                            val level = ctx.source.level
                                            val data = RankingSavedData.get(level)
                                            data.setLocked(locked)
                                            ModNetworking.broadcastRankingsRefresh(level)
                                            ctx.source.sendSuccess(
                                                {
                                                    if (locked) {
                                                        Component.translatable("commands.trainingdummy.rank.lock.locked")
                                                            .withStyle(ChatFormatting.RED)
                                                    } else {
                                                        Component.translatable("commands.trainingdummy.rank.lock.unlocked")
                                                            .withStyle(ChatFormatting.GREEN)
                                                    }
                                                },
                                                true
                                            )
                                            1
                                        }
                                )
                        )
                        .then(
                            Commands.literal("minDamage")
                                .executes { ctx ->
                                    val data = RankingSavedData.get(ctx.source.level)
                                    val current = data.minBaseDamageForRank
                                    val formatted = formatDamageValue(current)
                                    ctx.source.sendSuccess(
                                        {
                                            if (current <= 0.0) {
                                                Component.translatable("commands.trainingdummy.rank.mindamage.disabled")
                                                    .withStyle(ChatFormatting.AQUA)
                                            } else {
                                                Component.translatable("commands.trainingdummy.rank.mindamage.current", formatted, formatted)
                                                    .withStyle(ChatFormatting.AQUA)
                                            }
                                        },
                                        false
                                    )
                                    1
                                }
                                .then(
                                    Commands.argument("valor", DoubleArgumentType.doubleArg(0.0))
                                        .executes { ctx ->
                                            val requested = DoubleArgumentType.getDouble(ctx, "valor")
                                            val level = ctx.source.level
                                            val data = RankingSavedData.get(level)
                                            val updated = data.setMinBaseDamage(requested)
                                            ModNetworking.broadcastRankingsRefresh(level)
                                            val formatted = formatDamageValue(updated)
                                            ctx.source.sendSuccess(
                                                {
                                                    if (updated <= 0.0) {
                                                        Component.translatable("commands.trainingdummy.rank.mindamage.set_zero")
                                                            .withStyle(ChatFormatting.GREEN)
                                                    } else {
                                                        Component.translatable("commands.trainingdummy.rank.mindamage.set_value", formatted, formatted)
                                                            .withStyle(ChatFormatting.YELLOW)
                                                    }
                                                },
                                                true
                                            )
                                            1
                                        }
                                )
                        )
                        .then(
                            Commands.literal("allowEntities")
                                .executes { ctx ->
                                    val data = RankingSavedData.get(ctx.source.level)
                                    val allowed = data.allowNonPlayerEntities
                                    ctx.source.sendSuccess(
                                        {
                                            if (allowed) {
                                                Component.translatable("commands.trainingdummy.rank.allow_entities.current_enabled")
                                                    .withStyle(ChatFormatting.GREEN)
                                            } else {
                                                Component.translatable("commands.trainingdummy.rank.allow_entities.current_disabled")
                                                    .withStyle(ChatFormatting.YELLOW)
                                            }
                                        },
                                        false
                                    )
                                    1
                                }
                                .then(
                                    Commands.argument("allow", BoolArgumentType.bool())
                                        .executes { ctx ->
                                            val allow = BoolArgumentType.getBool(ctx, "allow")
                                            val level = ctx.source.level
                                            val data = RankingSavedData.get(level)
                                            data.setAllowNonPlayerEntities(allow)
                                            ModNetworking.broadcastRankingsRefresh(level)
                                            ctx.source.sendSuccess(
                                                {
                                                    if (allow) {
                                                        Component.translatable("commands.trainingdummy.rank.allow_entities.enabled")
                                                            .withStyle(ChatFormatting.GREEN)
                                                    } else {
                                                        Component.translatable("commands.trainingdummy.rank.allow_entities.disabled")
                                                            .withStyle(ChatFormatting.YELLOW)
                                                    }
                                                },
                                                true
                                            )
                                            1
                                        }
                                )
                        )
                )
        )
    }

    private fun formatDamageValue(value: Double): String =
        if (value % 1.0 == 0.0) String.format(Locale.US, "%.1f", value)
        else String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
}
