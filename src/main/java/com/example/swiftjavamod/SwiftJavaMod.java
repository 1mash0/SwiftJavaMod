package com.example.swiftjavamod;

import com.mojang.logging.LogUtils;
import com.example.swiftjavamod.swift.SwiftBridge;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.swift.swiftkit.core.SwiftArena;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

// The value here should match an entry in the META-INF/mods.toml file
@Mod(SwiftJavaMod.MODID)
public final class SwiftJavaMod {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "swiftjavamod";
    // Directly reference a slf4j logger
    private static final Logger LOGGER = LogUtils.getLogger();
    // Create a Deferred Register to hold Blocks which will all be registered under the "examplemod" namespace
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, MODID);
    // Create a Deferred Register to hold Items which will all be registered under the "examplemod" namespace
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, MODID);
    // Create a Deferred Register to hold CreativeModeTabs which will all be registered under the "examplemod" namespace
    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    // Creates a new Block with the id "examplemod:example_block", combining the namespace and path
    public static final RegistryObject<Block> EXAMPLE_BLOCK = BLOCKS.register("example_block",
        () -> new Block(BlockBehaviour.Properties.of()
            .setId(BLOCKS.key("example_block"))
            .mapColor(MapColor.STONE)
        )
    );
    // Creates a new BlockItem with the id "examplemod:example_block", combining the namespace and path
    public static final RegistryObject<Item> EXAMPLE_BLOCK_ITEM = ITEMS.register("example_block",
        () -> new BlockItem(EXAMPLE_BLOCK.get(), new Item.Properties().setId(ITEMS.key("example_block")))
    );

    // Creates a new food item with the id "examplemod:example_id", nutrition 1 and saturation 2
    public static final RegistryObject<Item> EXAMPLE_ITEM = ITEMS.register("example_item",
        () -> new Item(new Item.Properties()
            .setId(ITEMS.key("example_item"))
            .food(new FoodProperties.Builder()
                .alwaysEdible()
                .nutrition(1)
                .saturationModifier(2f)
                .build()
            )
        )
    );

    // Creates a creative tab with the id "examplemod:example_tab" for the example item, that is placed after the combat tab
    public static final RegistryObject<CreativeModeTab> EXAMPLE_TAB = CREATIVE_MODE_TABS.register("example_tab", () -> CreativeModeTab.builder()
            .withTabsBefore(CreativeModeTabs.COMBAT)
            .icon(() -> EXAMPLE_ITEM.get().getDefaultInstance())
            .displayItems((parameters, output) -> {
                output.accept(EXAMPLE_ITEM.get()); // Add the example item to the tab. For your own tabs, this method is preferred over the event
            }).build());

    public SwiftJavaMod(FMLJavaModLoadingContext context) {
        var modBusGroup = context.getModBusGroup();

        // Register the commonSetup method for modloading
        FMLCommonSetupEvent.getBus(modBusGroup).addListener(this::commonSetup);

        // Register the Deferred Register to the mod event bus so blocks get registered
        BLOCKS.register(modBusGroup);
        // Register the Deferred Register to the mod event bus so items get registered
        ITEMS.register(modBusGroup);
        // Register the Deferred Register to the mod event bus so tabs get registered
        CREATIVE_MODE_TABS.register(modBusGroup);

        // Register the item to a creative tab
        BuildCreativeModeTabContentsEvent.BUS.addListener(SwiftJavaMod::addCreative);

        // Apply movement-related effects to players during gameplay
        TickEvent.PlayerTickEvent.Post.BUS.addListener(SwiftJavaMod::onPlayerTick);

        // Register our mod's ForgeConfigSpec so that Forge can create and load the config file for us
        context.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP");

        try {
            LOGGER.info("CALLING SWIFT FROM FORGE");
            var swiftResult = SwiftBridge.hello();
            LOGGER.info("SWIFT RESULT >> {}", swiftResult);
            LOGGER.info("ATTACK_SPEED_DEFAULT >> {}", SwiftBridge.attackSpeedDefault());
        } catch (Throwable throwable) {
            LOGGER.error("FAILED TO CALL SWIFT", throwable);
        }

        if (Config.logDirtBlock)
            LOGGER.info("DIRT BLOCK >> {}", ForgeRegistries.BLOCKS.getKey(Blocks.DIRT));

        LOGGER.info(Config.magicNumberIntroduction + Config.magicNumber);

        Config.items.forEach((item) -> LOGGER.info("ITEM >> {}", item.toString()));
    }

    private static void onPlayerTick(TickEvent.PlayerTickEvent.Post event) {
        var player = event.player();

        //noinspection resource
        if (player.level().isClientSide()) {
            return;
        }

        applyMovementSpeedModifier_swift(player);
        refreshJumpBoost(player);
        applyAttackDamageModifier(player);
    }

    private static void applyMovementSpeedModifier_swift(Player player) {
        SwiftBridge.applyMovementSpeedAttribute(player);
    }

    private static void applyMovementSpeedModifier(Player player) {
        var movementSpeed = player.getAttribute(Attributes.MOVEMENT_SPEED);

        final Identifier MOVEMENT_SPEED_MODIFIER_ID =
                Identifier.fromNamespaceAndPath(MODID, "movement_speed_modifier");

        final double MOVEMENT_SPEED_BONUS = 0.5D;

        if (movementSpeed == null || movementSpeed.hasModifier(MOVEMENT_SPEED_MODIFIER_ID)) {
            return;
        }

        movementSpeed.addOrUpdateTransientModifier(new AttributeModifier(
            MOVEMENT_SPEED_MODIFIER_ID,
            MOVEMENT_SPEED_BONUS,
            AttributeModifier.Operation.ADD_VALUE
        ));
    }

    private static void refreshJumpBoost(net.minecraft.world.entity.player.Player player) {
        refreshRule(player, MobEffects.JUMP_BOOST);
    }

    private static void applyAttackDamageModifier(Player player) {
        var attackDamage = player.getAttribute(Attributes.ATTACK_DAMAGE);

        final Identifier ATTACK_DAMAGE_MODIFIER_ID =
                Identifier.fromNamespaceAndPath(MODID, "attack_damage_modifier");

        final double ATTACK_DAMAGE_BONUS = 100.0D;

        if (attackDamage == null || attackDamage.hasModifier(ATTACK_DAMAGE_MODIFIER_ID)) {
            return;
        }

        attackDamage.addOrUpdateTransientModifier(new AttributeModifier(
                ATTACK_DAMAGE_MODIFIER_ID,
                ATTACK_DAMAGE_BONUS,
                AttributeModifier.Operation.ADD_VALUE
        ));
    }

    private static void refreshRule(
        net.minecraft.world.entity.player.Player player,
        Holder<MobEffect> effect
    ) {
        try (var arena = SwiftArena.ofConfined()) {
            var currentEffect = player.getEffect(effect);
            var rule = SwiftBridge.jumpBoostRule(arena);

            if (currentEffect != null
                    && !rule.shouldRefresh(currentEffect.getAmplifier(), currentEffect.getDuration())) {
                return;
            }

            player.addEffect(new MobEffectInstance(
                    effect,
                    rule.getDurationTicks(),
                    rule.getAmplifier(),
                    false,
                    false
            ));
        }
    }

    // Add the example block item to the building blocks tab
    private static void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS)
            event.accept(EXAMPLE_BLOCK_ITEM);
    }

    // You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
    @Mod.EventBusSubscriber(modid = MODID, value = Dist.CLIENT)
    public static class ClientModEvents {
        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            // Some client setup code
            LOGGER.info("HELLO FROM CLIENT SETUP");
            LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
        }
    }
}

