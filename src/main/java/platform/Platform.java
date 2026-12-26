package platform;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

//? if fabric {
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
//? if >=26.1 {
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
//?} else {
/*import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
*///?}
import net.fabricmc.loader.api.FabricLoader;
//?} else {
/*import net.minecraft.commands.Commands;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
//? if >=1.21.9 {
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
//?}
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
//? if >=26.4 {
/^import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
^///?} else {
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
//?}
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
*///?}

/**
 * Everything that differs between Fabric and NeoForge, behind one set of methods, so the features
 * themselves don't care which loader they run on. Features call these from their init methods.
 */
public final class Platform {
	/** Draws on the HUD. */
	public interface Hud {
		void draw(GuiGraphicsExtractor graphics, DeltaTracker delta);
	}

	/** Draws on top of a screen after it has drawn itself. */
	public interface ScreenDraw {
		void draw(Screen screen, GuiGraphicsExtractor graphics);
	}

	private Platform() {
	}

	/** Registers a key binding and returns it. */
	public static KeyMapping key(KeyMapping key) {
		//? if fabric {
		//? if >=26.1 {
		return KeyMappingHelper.registerKeyMapping(key);
		//?} else {
		/*return KeyBindingHelper.registerKeyBinding(key);
		*///?}
		//?} else {
		/*KEYS.add(key);
		return key;
		*///?}
	}

	/** Runs every client tick, at the end of the tick. */
	public static void onTick(Consumer<Minecraft> action) {
		//? if fabric {
		ClientTickEvents.END_CLIENT_TICK.register(action::accept);
		//?} else {
		/*NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> action.accept(Minecraft.getInstance()));
		*///?}
	}

	/** A client command with no arguments, like /osmium. */
	public static void command(String name, Runnable action) {
		//? if fabric {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) ->
				//? if >=26.1 {
				dispatcher.register(ClientCommands.literal(name).executes(c -> {
				//?} else {
				/*dispatcher.register(ClientCommandManager.literal(name).executes(c -> {
				*///?}
					action.run();
					return 1;
				})));
		//?} else {
		/*NeoForge.EVENT_BUS.addListener((RegisterClientCommandsEvent event) ->
				event.getDispatcher().register(Commands.literal(name).executes(c -> {
					action.run();
					return 1;
				})));
		*///?}
	}

	/** Draws on the HUD, above everything else. */
	public static void hud(Identifier id, Hud hud) {
		//? if fabric {
		//? if >=26.4 {
		/*net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(id, g -> hud.draw(g, g.deltaTracker()));
		*///?} elif >=1.21.6 {
		net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry.addLast(id, hud::draw);
		//?} else {
		/*net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback.EVENT.register(hud::draw);
		*///?}
		//?} else {
		/*HUDS.put(id, hud);
		*///?}
	}

	/** Runs once per frame while the world is being prepared for drawing. */
	public static void onWorldFrame(Consumer<DeltaTracker> action) {
		//? if fabric && >=26.1 {
		LevelExtractionEvents.END_EXTRACTION.register(context -> action.accept(context.deltaTracker()));
		//?} elif fabric && >=1.21.9 {
		/*net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.END_EXTRACTION.register(context -> action.accept(context.tickCounter()));
		*///?} elif fabric {
		/*net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.LAST.register(context -> action.accept(context.tickCounter()));
		*///?} elif >=1.21.9 {
		/*NeoForge.EVENT_BUS.addListener((ExtractLevelRenderStateEvent event) -> action.accept(event.getDeltaTracker()));
		*///?} elif >=1.21.6 {
		/*NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterLevel event) ->
				action.accept(event.getPartialTick()));
		*///?} else {
		/*NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderLevelStageEvent event) -> {
			if (event.getStage() == net.neoforged.neoforge.client.event.RenderLevelStageEvent.Stage.AFTER_LEVEL) {
				action.accept(event.getPartialTick());
			}
		});
		*///?}
	}


	/** Adds to item tooltips: called with the item and its tooltip rows, which can be appended to. */
	public interface TooltipAdd {
		void add(net.minecraft.world.item.ItemStack stack, List<net.minecraft.network.chat.Component> lines);
	}

	/** Runs whenever an item tooltip is built. */
	public static void onTooltip(TooltipAdd add) {
		//? if fabric {
		net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> add.add(stack, lines));
		//?} else {
		/*NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) ->
				add.add(event.getItemStack(), event.getToolTip()));
		*///?}
	}

	/** Runs after any screen has set up its buttons (again after every resize). */
	public static void onScreenInit(Consumer<Screen> action) {
		//? if fabric {
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> action.accept(screen));
		//?} else {
		/*SCREEN_INIT.add(action);
		*///?}
	}

	/** Draws on top of this screen every frame, until it is set up again or closed. */
	public static void afterScreenDraw(Screen screen, ScreenDraw draw) {
		//? if fabric {
		//? if >=26.4 {
		/*ScreenEvents.afterExtract(screen).register((s, graphics) -> draw.draw(s, graphics));
		*///?} else {
		//? if >=26.1 {
		ScreenEvents.afterExtract(screen).register((s, graphics, mouseX, mouseY, delta) -> draw.draw(s, graphics));
		//?} else {
		/*ScreenEvents.afterRender(screen).register((s, graphics, mouseX, mouseY, delta) -> draw.draw(s, graphics));
		*///?}
		//?}
		//?} else {
		/*SCREEN_DRAW.computeIfAbsent(screen, s -> new ArrayList<>()).add(draw);
		*///?}
	}

	/** Runs once when this screen closes. */
	public static void onScreenRemove(Screen screen, Runnable action) {
		//? if fabric {
		ScreenEvents.remove(screen).register(s -> action.run());
		//?} else {
		/*SCREEN_REMOVE.computeIfAbsent(screen, s -> new ArrayList<>()).add(action);
		*///?}
	}

	/** Runs before the features start. */
	static void setup() {
		//? if <1.21.11 {
		/*onWorldFrame(delta -> WORLD_TEXT.clear());
		hud(Identifier.fromNamespaceAndPath("osmiumutils", "world_text"), (graphics, delta) -> drawWorldText(graphics));
		*///?}
	}

	//? if <1.21.11 {
	/*private record WorldText(String text, net.minecraft.world.phys.Vec3 pos, int color, float scale) {
	}

	private static final List<WorldText> WORLD_TEXT = new ArrayList<>();

	/^*
	 * Before 1.21.11 there is no billboard text in the world, so text that would float there is drawn on the
	 * HUD at the same spot and size instead. {@code scale} is the text gizmo's scale (16ths of a block per pixel).
	 ^/
	public static void worldText(String text, net.minecraft.world.phys.Vec3 pos, int color, float scale) {
		WORLD_TEXT.add(new WorldText(text, pos, color, scale));
	}

	private static void drawWorldText(GuiGraphicsExtractor graphics) {
		Minecraft mc = Minecraft.getInstance();
		net.minecraft.client.Camera camera = mc.gameRenderer.getMainCamera();
		net.minecraft.world.phys.Vec3 eye = camera.getPosition();
		org.joml.Vector3f look = camera.getLookVector();
		org.joml.Vector3f up = camera.getUpVector();
		for (WorldText t : WORLD_TEXT) {
			net.minecraft.world.phys.Vec3 rel = t.pos().subtract(eye);
			if (rel.x * look.x() + rel.y * look.y() + rel.z * look.z() < 0.1) {
				continue; // behind the camera
			}
			double unit = t.scale() / 16.0;
			net.minecraft.world.phys.Vec3 top = project(t.pos());
			net.minecraft.world.phys.Vec3 below = project(t.pos().add(-up.x() * unit, -up.y() * unit, -up.z() * unit));
			float x = (float) ((top.x + 1) / 2 * graphics.guiWidth());
			float y = (float) ((1 - top.y) / 2 * graphics.guiHeight());
			float pixel = (float) ((top.y - below.y) / 2 * graphics.guiHeight());
			if (!(pixel > 0)) {
				continue;
			}
			//? if >=1.21.6 {
			graphics.pose().pushMatrix();
			graphics.pose().translate(x, y);
			graphics.pose().scale(pixel, pixel);
			//?} else {
			/^graphics.pose().pushPose();
			graphics.pose().translate(x, y, 0);
			graphics.pose().scale(pixel, pixel, 1);
			^///?}
			graphics.text(mc.font, t.text(), -mc.font.width(t.text()) / 2, 0, t.color(), false);
			//? if >=1.21.6 {
			graphics.pose().popMatrix();
			//?} else {
			/^graphics.pose().popPose();
			^///?}
		}
	}

	/^* A world position to screen coordinates (-1..1, y up). ^/
	private static net.minecraft.world.phys.Vec3 project(net.minecraft.world.phys.Vec3 pos) {
		Minecraft mc = Minecraft.getInstance();
		//? if >=1.21.6 {
		return mc.gameRenderer.projectPointToScreen(pos);
		//?} else {
		/^net.minecraft.client.Camera camera = mc.gameRenderer.getMainCamera();
		org.joml.Matrix4f matrix = new org.joml.Matrix4f(mc.gameRenderer.getProjectionMatrix(mc.options.fov().get()))
				.mul(new org.joml.Matrix4f().rotation(camera.rotation().conjugate(new org.joml.Quaternionf())));
		return new net.minecraft.world.phys.Vec3(matrix.transformProject(pos.subtract(camera.getPosition()).toVector3f()));
		^///?}
	}
	*///?}

	/** True if a mod with this id is installed. */
	public static boolean modLoaded(String id) {
		//? if fabric {
		return FabricLoader.getInstance().isModLoaded(id);
		//?} else {
		/*return net.neoforged.fml.ModList.get().isLoaded(id);
		*///?}
	}

	/** The game's config folder. */
	public static Path configDir() {
		//? if fabric {
		return FabricLoader.getInstance().getConfigDir();
		//?} else {
		/*return FMLPaths.CONFIGDIR.get();
		*///?}
	}

	/**
	 * The classes other features hand to the main menu ("myutils_menu", "myutils_commands"). On Fabric
	 * these come from fabric.mod.json entrypoints of any mod; on NeoForge from {@link #ENTRYPOINTS}.
	 */
	@SuppressWarnings("unchecked")
	public static <T> List<T> entrypoints(String name, Class<T> type) {
		//? if fabric {
		return FabricLoader.getInstance().getEntrypoints(name, type);
		//?} else {
		/*List<T> out = new ArrayList<>();
		for (String className : ENTRYPOINTS.getOrDefault(name, List.of())) {
			try {
				out.add((T) Class.forName(className).getDeclaredConstructor().newInstance());
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException("Can't create " + className, e);
			}
		}
		return out;
		*///?}
	}

	/** NeoForge stand-in for the fabric.mod.json menu entrypoints: keep in step with fabric.mod.json. */
	static final Map<String, List<String>> ENTRYPOINTS = Map.of(
			"myutils_menu", List.of("statshud.StatsHudMenu", "damagepreview.DamagePreviewMenu", "tabinfo.TabInfoMenu", "datainspect.DataInspectMenu",
					"imagetext.ImageTextMenu", "fpsping.FpsPingMenu", "coords.CoordsMenu", "freelook.FreeLookMenu", "saturation.SaturationMenu",
					"skinchanger.SkinChangerMenu"),
			"myutils_commands", List.of("statshud.StatsHudMenu$Commands", "damagepreview.DamagePreviewMenu$Commands",
					"datainspect.DataInspectMenu$Commands", "imagetext.ImageTextMenu$Commands",
					"skinchanger.SkinChangerMenu$Commands"));

	//? if neoforge {
	/*private static final List<KeyMapping> KEYS = new ArrayList<>();
	private static final Map<Identifier, Hud> HUDS = new java.util.LinkedHashMap<>();
	private static final List<Consumer<Screen>> SCREEN_INIT = new ArrayList<>();
	private static final Map<Screen, List<ScreenDraw>> SCREEN_DRAW = new WeakHashMap<>();
	private static final Map<Screen, List<Runnable>> SCREEN_REMOVE = new WeakHashMap<>();

	// Called once from the NeoForge entry point, before any feature registers anything.
	static void init(IEventBus modBus) {
		modBus.addListener((RegisterKeyMappingsEvent event) -> KEYS.forEach(event::register));
		//? if >=26.4 {
		/^modBus.addListener((RegisterHudLayersEvent event) ->
				HUDS.forEach((id, hud) -> event.registerAboveAll(id, g -> hud.draw(g, g.deltaTracker()))));
		^///?} else {
		modBus.addListener((RegisterGuiLayersEvent event) -> HUDS.forEach((id, hud) -> event.registerAboveAll(id, hud::draw)));
		//?}
		NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Pre event) -> SCREEN_DRAW.remove(event.getScreen()));
		NeoForge.EVENT_BUS.addListener((ScreenEvent.Init.Post event) -> SCREEN_INIT.forEach(a -> a.accept(event.getScreen())));
		NeoForge.EVENT_BUS.addListener((ScreenEvent.Render.Post event) -> {
			List<ScreenDraw> draws = SCREEN_DRAW.get(event.getScreen());
			if (draws != null) {
				draws.forEach(d -> d.draw(event.getScreen(), event.getGuiGraphics()));
			}
		});
		NeoForge.EVENT_BUS.addListener((ScreenEvent.Closing event) -> {
			SCREEN_DRAW.remove(event.getScreen());
			List<Runnable> removes = SCREEN_REMOVE.remove(event.getScreen());
			if (removes != null) {
				removes.forEach(Runnable::run);
			}
		});
	}
	*///?}
}
