package com.mc1510ty.NoKillEntity.paperfolia.v26_3;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.EntitySelectorArgumentResolver;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Main extends JavaPlugin implements Listener {

    //Folia対応必須

    private final Set<EntityType> protectedEntities =
            ConcurrentHashMap.newKeySet();

    private final Set<UUID> killBypass =
            ConcurrentHashMap.newKeySet();

    @Override
    public void onEnable() {
        saveDefaultConfig();

        loadProtectedEntities();

        getServer().getPluginManager().registerEvents(this, this);

        registerCommands();
    }

    private void loadProtectedEntities() {
        protectedEntities.clear();

        for (String name : getConfig().getStringList("entities")) {
            try {
                protectedEntities.add(
                        EntityType.valueOf(name.toUpperCase(Locale.ROOT))
                );
            } catch (IllegalArgumentException e) {
                getLogger().warning("不明なEntityType: " + name);
            }
        }
    }

    private void registerCommands() {


        LiteralArgumentBuilder<CommandSourceStack> noKillEntityCommand =
                Commands.literal("nokillentity")
                        .then(createKillCommand("kill"))
                        .then(
                                Commands.literal("reload")
                                        .requires(source ->
                                                source.getSender().hasPermission(
                                                        "nokillentity.reload"
                                                )
                                        )
                                        .executes(context -> {
                                            getServer().getGlobalRegionScheduler().run(this, task -> {
                                                reloadConfig();
                                                loadProtectedEntities();
                                            });

                                            context.getSource().getSender()
                                                    .sendMessage("configを再読み込みしました");

                                            return 1;
                                        })
                        )
                        .then(
                                Commands.literal("add")
                                        .requires(source ->
                                                source.getSender().hasPermission("nokillentity.add")
                                        )
                                        .then(
                                                Commands.argument("entity", ArgumentTypes.resource((RegistryKey.ENTITY_TYPE)))
                                                        .suggests((context, builder) -> {
                                                            for (EntityType type : EntityType.values()) {
                                                                if (type.isAlive()) {
                                                                    builder.suggest(
                                                                            type.name().toLowerCase(Locale.ROOT)
                                                                    );
                                                                }
                                                            }
                                                            return builder.buildFuture();
                                                        })
                                                        .executes(context -> {

                                                            EntityType type = context.getArgument("entity", EntityType.class);

                                                            if (!type.isAlive()) {
                                                                context.getSource().getSender()
                                                                        .sendMessage("LivingEntityを指定してください");
                                                                return 0;
                                                            }

                                                            if (!protectedEntities.add(type)) {
                                                                context.getSource().getSender()
                                                                        .sendMessage("既に登録されています");
                                                                return 0;
                                                            }

                                                            saveProtectedEntities();

                                                            context.getSource().getSender()
                                                                    .sendMessage(type.name() + "を保護対象に追加しました");

                                                            return 1;
                                                        })
                                        )
                        )
                        .then(
                                Commands.literal("remove")
                                        .requires(source ->
                                                source.getSender().hasPermission("nokillentity.remove")
                                        )
                                        .then(
                                                Commands.argument("entity", ArgumentTypes.resource((RegistryKey.ENTITY_TYPE)))
                                                        .suggests((context, builder) -> {
                                                            for (EntityType type : EntityType.values()) {
                                                                if (type.isAlive()) {
                                                                    builder.suggest(
                                                                            type.name().toLowerCase(Locale.ROOT)
                                                                    );
                                                                }
                                                            }
                                                            return builder.buildFuture();
                                                        })
                                                        .executes(context -> {
                                                            EntityType type = context.getArgument("entity", EntityType.class);

                                                            if (!protectedEntities.remove(type)) {
                                                                context.getSource().getSender()
                                                                        .sendMessage("登録されていません");
                                                                return 0;
                                                            }

                                                            saveProtectedEntities();

                                                            context.getSource().getSender()
                                                                    .sendMessage(type.name() + "を保護対象から削除しました");

                                                            return 1;
                                                        })
                                        )
                        );


        getLifecycleManager().registerEventHandler(
                LifecycleEvents.COMMANDS,
                commands -> {

                    // バニラの /kill を上書き
                    commands.registrar().register(
                            createKillCommand("kill").build()
                    );

                    // /nokillentity を登録
                    commands.registrar().register(
                            noKillEntityCommand.build()
                    );

                }
        );
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {

        UUID uuid = event.getEntity().getUniqueId();

        // プラグイン自身のkill処理なら保護判定をスキップ
        if (killBypass.remove(uuid)) {
            return;
        }

        EntityType type = event.getEntity().getType();

        if (protectedEntities.contains(type)) {
            event.setCancelled(true);
        }
    }

    private void saveProtectedEntities() {
        getServer().getGlobalRegionScheduler().run(this, task -> {
            getConfig().set(
                    "entities",
                    protectedEntities.stream()
                            .map(EntityType::name)
                            .sorted()
                            .toList()
            );

            saveConfig();
        });
    }


    private LiteralArgumentBuilder<CommandSourceStack> createKillCommand(String name) {

        return Commands.literal(name)
                .requires(source ->
                        source.getSender().hasPermission("nokillentity.kill")
                )
                // /kill と同じく、引数なしなら実行者自身
                .executes(context -> {
                    Entity executor = context.getSource().getExecutor();

                    if (executor == null) {
                        context.getSource().getSender()
                                .sendMessage("対象を指定してください");
                        return 0;
                    }

                    scheduleKill(executor);
                    return 1;
                })
                .then(
                        Commands.argument("targets", ArgumentTypes.entities())
                                .executes(this::executeKill)
                );
    }

    private String getTargetInput(CommandContext<CommandSourceStack> context) {

        var nodes = context.getNodes();

        var range = nodes.get(nodes.size() - 1).getRange();

        return context.getInput().substring(
                range.getStart(),
                range.getEnd()
        );
    }


    private boolean isUnfilteredAllEntities(String input) {
        return input.equals("@e")
                || input.matches("@e\\[\\s*\\]");
    }


    private int executeKill(
            CommandContext<CommandSourceStack> context
    ) throws CommandSyntaxException {

        String input = getTargetInput(context);

        // 無指定の @e を拒否
        if (isUnfilteredAllEntities(input)) {
            context.getSource().getSender()
                    .sendMessage("詳細指定のない@eは使用できません(誤爆対策)");

            return 0;
        }

        // 対象を取得
        EntitySelectorArgumentResolver resolver =
                context.getArgument(
                        "targets",
                        EntitySelectorArgumentResolver.class
                );

        List<Entity> targets = resolver.resolve(context.getSource());

        // 対象をkill
        for (Entity entity : targets) {
            scheduleKill(entity);
        }

        context.getSource().getSender()
                .sendMessage("対象 " + targets.size() + " 件にkill処理を予約しました");

        return targets.size();
    }

    private static final DamageSource KILL_DAMAGE_SOURCE =
            DamageSource.builder(DamageType.GENERIC_KILL).build();


    private void scheduleKill(Entity entity) {

        entity.getScheduler().run(this, task -> {

            if (entity instanceof LivingEntity living) {

                UUID uuid = living.getUniqueId();

                // 保護判定を一時的に無効化
                killBypass.add(uuid);

                try {
                    living.kill(KILL_DAMAGE_SOURCE);
                } finally {
                    // 必ず解除
                    killBypass.remove(uuid);
                }

            } else {
                entity.remove();
            }

        }, null);
    }

}
