package net.litetex.capes.menu.advanced;

import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.OptionGroup;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.BooleanControllerBuilder;
import dev.isxander.yacl3.api.controller.EnumControllerBuilder;
import net.litetex.capes.Capes;
import net.litetex.capes.config.AnimatedCapesHandling;
import net.litetex.capes.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;


/**
 * Settings screen built with YetAnotherConfigLib. Only loaded when YACL is installed (see {@link AdvancedScreens}).
 */
public final class YaclAdvancedScreen
{
	public static Screen create(final Screen parent)
	{
		final Capes capes = Capes.instance();
		final Config config = capes.config();
		final Config defaults = Config.createDefault();
		
		final Option<Boolean> onlyLoadForSelf = Option.<Boolean>createBuilder()
			.name(Component.literal("Only load your cape"))
			.description(OptionDescription.of(Component.literal(
				"Don't load the capes of other players. Saves bandwidth and RAM.")))
			.binding(defaults.isOnlyLoadForSelf(), config::isOnlyLoadForSelf, config::setOnlyLoadForSelf)
			.controller(BooleanControllerBuilder::create)
			.build();
		
		final Option<AnimatedCapesHandling> animated = Option.<AnimatedCapesHandling>createBuilder()
			.name(Component.literal("Animated capes"))
			.description(OptionDescription.of(Component.literal(
				"On: capes animate. Frozen: only the first frame is shown (less RAM). Off: animated capes are ignored.")))
			.binding(
				defaults.getAnimatedCapesHandling(),
				config::getAnimatedCapesHandling,
				config::setAnimatedCapesHandling)
			.controller(opt -> EnumControllerBuilder.create(opt)
				.enumClass(AnimatedCapesHandling.class)
				.formatValue(value -> switch(value)
				{
					case ON -> Component.literal("On");
					case FROZEN -> Component.literal("Frozen");
					case OFF -> Component.literal("Off");
				}))
			.build();
		
		final Option<Boolean> elytra = Option.<Boolean>createBuilder()
			.name(Component.literal("Elytra texture"))
			.description(OptionDescription.of(Component.literal(
				"Use the cape texture for the elytra if it is wide enough (2:1 sheet).")))
			.binding(defaults.isEnableElytraTexture(), config::isEnableElytraTexture, config::setEnableElytraTexture)
			.controller(BooleanControllerBuilder::create)
			.build();
		
		final Option<Boolean> activateExternal = restartOption(
			"Activate external providers",
			"Automatically enable external providers (mods/local) when they are loaded for the first time.",
			defaults.isActivateExternalProvidersOnInitialLoad(),
			config::isActivateExternalProvidersOnInitialLoad,
			config::setActivateExternalProvidersOnInitialLoad);
		
		final Option<Boolean> loadMods = restartOption(
			"Load providers from mods",
			"Load cape providers that other mods offer.",
			defaults.isLoadProvidersFromMods(),
			config::isLoadProvidersFromMods,
			config::setLoadProvidersFromMods);
		
		final Option<Boolean> loadLocal = restartOption(
			"Load local providers",
			"Load simple local providers from config/cape-provider and config/cape-provider/simple-custom (My Capes).",
			defaults.isLoadSimpleLocalProvidersFromFilesystem(),
			config::isLoadSimpleLocalProvidersFromFilesystem,
			config::setLoadSimpleLocalProvidersFromFilesystem);
		
		final Option<Boolean> debug = Option.<Boolean>createBuilder()
			.name(Component.literal("Debug logging"))
			.description(OptionDescription.of(
				Component.literal("Writes detailed cape loading information (provider, resolver, size, frames) "
					+ "to logs/latest.log. Lines start with [CP-DEBUG]."),
				Component.literal("Turn this on when something doesn't load and send me the log lines.")
					.withStyle(ChatFormatting.GRAY)))
			.binding(defaults.isDebugLogging(), config::isDebugLogging, config::setDebugLogging)
			.controller(BooleanControllerBuilder::create)
			.build();
		
		final ButtonOption reset = ButtonOption.createBuilder()
			.name(Component.literal("Reset all settings"))
			.text(Component.literal("Reset"))
			.description(OptionDescription.of(Component.literal(
				"Resets ALL Cape Provider Plus settings (including active providers) to the defaults.")))
			.action(screen -> {
				capes.reset();
				capes.saveConfigAndMarkRefresh();
				capes.refreshIfMarked();
				Minecraft.getInstance().setScreenAndShow(create(parent));
			})
			.build();
		
		return YetAnotherConfigLib.createBuilder()
			.title(Component.literal("Cape Provider Plus"))
			.category(ConfigCategory.createBuilder()
				.name(Component.literal("General"))
				.group(OptionGroup.createBuilder()
					.name(Component.literal("Capes"))
					.option(onlyLoadForSelf)
					.option(animated)
					.option(elytra)
					.build())
				.group(OptionGroup.createBuilder()
					.name(Component.literal("Providers"))
					.description(OptionDescription.of(Component.literal("These need a restart to take effect.")))
					.option(activateExternal)
					.option(loadMods)
					.option(loadLocal)
					.build())
				.build())
			.category(ConfigCategory.createBuilder()
				.name(Component.literal("Debug"))
				.option(debug)
				.option(reset)
				.build())
			.save(() -> {
				capes.saveConfigAndMarkRefresh();
				capes.refreshIfMarked();
			})
			.build()
			.generateScreen(parent);
	}
	
	private static Option<Boolean> restartOption(
		final String name,
		final String description,
		final boolean defaultValue,
		final java.util.function.Supplier<Boolean> getter,
		final java.util.function.Consumer<Boolean> setter)
	{
		return Option.<Boolean>createBuilder()
			.name(Component.literal(name))
			.description(OptionDescription.of(
				Component.literal(description),
				Component.literal("Requires a restart to take effect.").withStyle(ChatFormatting.ITALIC)))
			.binding(defaultValue, getter, setter)
			.controller(BooleanControllerBuilder::create)
			.build();
	}
	
	private YaclAdvancedScreen()
	{
	}
}
