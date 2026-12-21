package dev.deadlydelivery;

import com.mojang.logging.LogUtils;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.Commands;
import org.slf4j.Logger;

public final class DeadlyDelivery implements ModInitializer {
    public static final String MOD_ID = "deadlydelivery";
    public static final Logger LOGGER = LogUtils.getLogger();

    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
            dispatcher.register(Commands.literal("dd")
                .then(Commands.literal("info")
                    .executes(context -> {
                        context.getSource().sendSuccess(
                            () -> Component.literal("Deadly Delivery 0.1.0 — mod is loaded."),
                            false
                        );
                        return 1;
                    }))
            )
        );

        LOGGER.info("Deadly Delivery initialized.");
    }
}
