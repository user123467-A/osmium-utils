package statshud;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import statshud.Ui.Btn;
import statshud.Ui.Control;
import statshud.Ui.Label;

/**
 * Pick, item by item, which of your packs each texture comes from. PVP shows the
 * usual fighting gear; ALL shows every texture any of your packs changes. Apply
 * builds the mix and reloads.
 */
public class PackMixerScreen extends Screen {
	private static final int TOP = 18;
	private static final int BOTTOM = 20;
	private static final int LIST_W = 132;
	private static final int INSPECT_W = 118;
	private static final int ROW_H = 18;
	private static final int CELL = 50;

	/** One row of the list: a name, the textures it covers, and an icon. */
	public record Entry(String name, List<String> textures, ItemStack icon, String heading) {
		String main() {
			return textures.get(0);
		}
	}

	private final Ui.Tab tab;
	private final List<Control> controls = new ArrayList<>();
	private final List<Entry> entries = new ArrayList<>();
	private List<Entry> shown = new ArrayList<>();
	/** What the list shows: a heading (String) before each group, then its entries. */
	private List<Object> rows = new ArrayList<>();
	private static final Deque<Map<String, String>> UNDO = new ArrayDeque<>();
	private static String selectedName;
	private static String inspectSource;
	private EditBox search;
	private int listScroll;
	private int gridScroll;
	private String status = "";

	// presets popup
	private boolean presetsOpen;
	private EditBox presetName;
	private final List<Control> presetControls = new ArrayList<>();

	public PackMixerScreen(Ui.Tab tab) {
		super(Component.literal("Pack Mixer"));
		this.tab = tab;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ------------------------------------------------------------------ entries

	private static final String[][] PVP = {
			{"Weapons", "netherite_sword", "diamond_sword", "iron_sword", "golden_sword", "stone_sword", "wooden_sword",
					"copper_sword", "mace", "trident", "bow:bow,bow_pulling_0,bow_pulling_1,bow_pulling_2",
					"crossbow:crossbow_standby,crossbow_pulling_0,crossbow_pulling_1,crossbow_pulling_2,crossbow_arrow,crossbow_firework",
					"arrow", "netherite_axe", "diamond_axe", "iron_axe"},
			{"Armor", "netherite_helmet", "netherite_chestplate", "netherite_leggings", "netherite_boots", "diamond_helmet",
					"diamond_chestplate", "diamond_leggings", "diamond_boots", "iron_helmet", "iron_chestplate",
					"iron_leggings", "iron_boots", "elytra", "turtle_helmet"},
			{"Worn armor", "#Netherite worn:entity/equipment/humanoid/netherite,entity/equipment/humanoid_leggings/netherite",
					"#Diamond worn:entity/equipment/humanoid/diamond,entity/equipment/humanoid_leggings/diamond",
					"#Iron worn:entity/equipment/humanoid/iron,entity/equipment/humanoid_leggings/iron",
					"#Elytra worn:entity/equipment/wings/elytra"},
			{"Utility", "totem_of_undying", "golden_apple", "ender_pearl", "splash_potion:splash_potion,potion_overlay",
					"potion:potion,potion_overlay", "wind_charge", "firework_rocket", "experience_bottle", "fishing_rod",
					"flint_and_steel", "water_bucket", "lava_bucket", "cooked_beef", "golden_carrot", "end_crystal",
					"#Cobweb:block/cobweb", "#Obsidian:block/obsidian"},
			{"Tools", "netherite_pickaxe", "diamond_pickaxe", "iron_pickaxe", "netherite_shovel", "diamond_shovel"},
	};

	private void buildEntries() {
		entries.clear();
		if (tab == Ui.Tab.PVP) {
			for (String[] group : PVP) {
				for (int i = 1; i < group.length; i++) {
					Entry entry = pvpEntry(group[0], group[i]);
					if (entry != null) {
						entries.add(entry);
					}
				}
			}
		} else {
			// Every texture that at least one of your packs (or you) changed, grouped by folder.
			Map<String, java.util.TreeSet<String>> byFolder = new TreeMap<>();
			for (PackMixer.Source source : PackMixer.sources()) {
				if (source.id().equals(PackMixer.VANILLA)) {
					continue;
				}
				for (String texture : source.textures()) {
					byFolder.computeIfAbsent(PackMixer.folder(texture), k -> new java.util.TreeSet<>()).add(texture);
				}
			}
			for (Map.Entry<String, java.util.TreeSet<String>> folder : byFolder.entrySet()) {
				for (String texture : folder.getValue()) {
					String heading = folder.getKey().isEmpty() ? "Other" : prettyFolder(folder.getKey());
					entries.add(new Entry(PackMixer.prettyName(texture), List.of(texture), iconFor(texture), heading));
				}
			}
		}
		filter();
	}

	/** "diamond_sword", "bow:bow,bow_pulling_0" or "#Name:block/cobweb" -> an entry, or null if no pack has it. */
	private static Entry pvpEntry(String heading, String spec) {
		String name;
		String[] parts;
		if (spec.startsWith("#")) {
			int colon = spec.indexOf(':');
			name = spec.substring(1, colon);
			parts = spec.substring(colon + 1).split(",");
			for (int i = 0; i < parts.length; i++) {
				parts[i] = "minecraft:textures/" + parts[i] + ".png";
			}
		} else {
			int colon = spec.indexOf(':');
			String id = colon < 0 ? spec : spec.substring(0, colon);
			parts = (colon < 0 ? spec : spec.substring(colon + 1)).split(",");
			for (int i = 0; i < parts.length; i++) {
				parts[i] = PackMixer.item(parts[i]);
			}
			Item item = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(id)).orElse(null);
			name = item == null ? PackMixer.prettyName(parts[0]) : new ItemStack(item).getHoverName().getString();
		}
		if (PackMixer.sourcesFor(parts[0]).isEmpty()) {
			return null;
		}
		return new Entry(name, List.of(parts), iconFor(parts[0]), heading);
	}

	private static ItemStack iconFor(String texture) {
		if (!PackMixer.folder(texture).equals("item")) {
			String path = Identifier.parse(texture).getPath();
			String name = path.substring(path.lastIndexOf('/') + 1).replace(".png", "");
			if (PackMixer.folder(texture).equals("block")) {
				Item item = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(name)).orElse(null);
				return item == null ? ItemStack.EMPTY : new ItemStack(item);
			}
			return ItemStack.EMPTY;
		}
		String path = Identifier.parse(texture).getPath();
		String name = path.substring(path.lastIndexOf('/') + 1).replace(".png", "");
		Item item = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(name)).orElse(null);
		return item == null ? ItemStack.EMPTY : new ItemStack(item);
	}

	private static String prettyFolder(String folder) {
		return switch (folder) {
			case "item" -> "Items";
			case "block" -> "Blocks";
			case "entity" -> "Mobs & entities";
			case "gui" -> "HUD & GUI";
			case "particle" -> "Particles";
			case "environment" -> "Sky & weather";
			case "painting" -> "Paintings";
			case "trims" -> "Armor trims";
			default -> PackMixer.prettyName(folder);
		};
	}

	private void filter() {
		String query = search == null ? "" : search.getValue().toLowerCase(Locale.ROOT).strip();
		shown = new ArrayList<>();
		for (Entry entry : entries) {
			if (query.isEmpty() || entry.name().toLowerCase(Locale.ROOT).contains(query)
					|| entry.main().toLowerCase(Locale.ROOT).contains(query)) {
				shown.add(entry);
			}
		}
		rows = new ArrayList<>();
		String heading = null;
		for (Entry entry : shown) {
			if (!entry.heading().equals(heading)) {
				heading = entry.heading();
				rows.add(heading);
			}
			rows.add(entry);
		}
		listScroll = Math.clamp(listScroll, 0, Math.max(0, rows.size() - visibleRows()));
	}

	private Entry selected() {
		for (Entry entry : shown) {
			if (entry.name().equals(selectedName)) {
				return entry;
			}
		}
		return shown.isEmpty() ? null : shown.get(0);
	}

	// ------------------------------------------------------------------ layout

	@Override
	protected void init() {
		controls.clear();
		PackMixer.forgetActive();
		buildEntries();
		Ui.lastTab = tab;
		controls.add(new Label(6, 4, "Pack Mixer", Ui.GOLD));
		Ui.tabs(controls, 6 + font.width("Pack Mixer") + 10, 3, tab);
		controls.add(new Label(this.width - 130, 4, () -> PackMixer.packCount() + " packs · " + PackMixer.get().picks.size()
				+ " picks", Ui.GRAY));

		search = new EditBox(font, 4, TOP + 3, LIST_W - 8, 13, Component.literal("Search"));
		search.setHint(Component.literal(tab == Ui.Tab.PVP ? "Search gear..." : "Search textures...")
				.withStyle(s -> s.withColor(0x707070)));
		search.setResponder(v -> filter());
		addRenderableWidget(search);

		controls.add(new Btn(this.width - INSPECT_W - 46, TOP + 3, 40, 13, () -> "Undo", () -> false, this::undo));

		// Inspector buttons
		int ix = this.width - INSPECT_W + 6;
		int iw = INSPECT_W - 12;
		int iy = TOP + 122;
		controls.add(new Btn(ix, iy, iw, 14, () -> "Use this", () -> inspectedIsPicked(), this::useInspected));
		controls.add(new Btn(ix, iy + 17, iw, 14, "Edit this texture", this::editInspected));
		controls.add(new Btn(ix, iy + 34, iw, 14, "Back to vanilla", () -> {
			Entry entry = selected();
			if (entry != null) {
				pick(entry, PackMixer.VANILLA);
			}
		}));

		// Bottom bar
		int by = this.height - BOTTOM + 3;
		controls.add(new Btn(4, by, 62, 14, "Main packs", this::openMainPacks));
		controls.add(new Btn(70, by, 50, 14, "Presets", this::openPresets));
		controls.add(new Btn(124, by, 50, 14, "Rescan", () -> {
			PackMixer.rescan();
			status = "Found " + PackMixer.packCount() + " packs";
			rebuildWidgets();
		}));
		controls.add(new Btn(this.width - 64, by, 60, 14, () -> "Apply", PackMixer::unapplied, this::applyMix));
		if (presetsOpen) {
			openPresets();
		}
	}

	private int visibleRows() {
		return Math.max(1, (this.height - BOTTOM - (TOP + 20)) / ROW_H);
	}

	// ------------------------------------------------------------------ actions

	private void pick(Entry entry, String sourceId) {
		UNDO.push(new TreeMap<>(PackMixer.get().picks));
		while (UNDO.size() > 50) {
			UNDO.removeLast();
		}
		PackMixer.Source source = PackMixer.source(sourceId);
		for (String texture : entry.textures()) {
			if (sourceId.equals(PackMixer.VANILLA) || (source != null && source.textures().contains(texture))) {
				PackMixer.setPick(texture, sourceId);
			} else {
				PackMixer.setPick(texture, PackMixer.VANILLA);
			}
		}
		inspectSource = sourceId;
		status = "";
	}

	private void undo() {
		if (UNDO.isEmpty()) {
			return;
		}
		Map<String, String> previous = UNDO.pop();
		PackMixer.get().picks.clear();
		PackMixer.get().picks.putAll(previous);
		PackMixer.markUnapplied();
		PackMixer.save();
		status = "";
	}

	private boolean inspectedIsPicked() {
		Entry entry = selected();
		return entry != null && inspected(entry).equals(PackMixer.pick(entry.main()));
	}

	private String inspected(Entry entry) {
		List<PackMixer.Source> sources = PackMixer.sourcesFor(entry.main());
		for (PackMixer.Source source : sources) {
			if (source.id().equals(inspectSource)) {
				return inspectSource;
			}
		}
		return PackMixer.pick(entry.main());
	}

	private void useInspected() {
		Entry entry = selected();
		if (entry != null) {
			pick(entry, inspected(entry));
		}
	}

	private void editInspected() {
		Entry entry = selected();
		if (entry == null) {
			return;
		}
		TextureEditorScreen editor = new TextureEditorScreen();
		editor.openTexture(entry.main(), inspected(entry));
		Ui.lastTab = Ui.Tab.CREATE;
		Minecraft.getInstance().gui.setScreen(editor);
	}

	private void applyMix() {
		status = "Applying...";
		PackMixer.apply().whenComplete((v, e) -> status = PackMixer.lastMessage());
	}

	private void openMainPacks() {
		Minecraft mc = Minecraft.getInstance();
		Screen back = this;
		mc.gui.setScreen(new PackSelectionScreen(mc.getResourcePackRepository(), repo -> {
			mc.options.updateResourcePacks(repo);
			PackMixer.rescan();
			mc.gui.setScreen(back);
		}, mc.getResourcePackDirectory(), Component.literal("Main packs")));
	}

	// ------------------------------------------------------------------ presets popup

	private int[] presetPanel() {
		int w = 220;
		int h = Math.min(200, this.height - 40);
		return new int[] {(this.width - w) / 2, (this.height - h) / 2, w, h};
	}

	private void openPresets() {
		presetsOpen = true;
		presetControls.clear();
		int[] p = presetPanel();
		if (presetName != null) {
			removeWidget(presetName);
		}
		presetName = new EditBox(font, p[0] + 6, p[1] + 20, p[2] - 60, 14, Component.literal("Name"));
		presetName.setHint(Component.literal("Name for your picks").withStyle(s -> s.withColor(0x707070)));
		addRenderableWidget(presetName);
		presetControls.add(new Btn(p[0] + p[2] - 50, p[1] + 20, 44, 14, "Save", () -> {
			String name = presetName.getValue().strip();
			if (!name.isEmpty()) {
				PackMixer.savePreset(name);
				status = "Saved preset " + name;
				openPresets();
			}
		}));
		int y = p[1] + 42;
		for (String name : PackMixer.get().presets.keySet()) {
			if (y > p[1] + p[3] - 36) {
				break;
			}
			int count = PackMixer.get().presets.get(name).size();
			presetControls.add(new Label(p[0] + 6, y + 3, Ui.fit(name, p[2] - 110) + " (" + count + ")", Ui.WHITE));
			presetControls.add(new Btn(p[0] + p[2] - 98, y, 44, 14, "Load", () -> {
				UNDO.push(new TreeMap<>(PackMixer.get().picks));
				PackMixer.loadPreset(name);
				status = "Loaded " + name + ", not applied yet";
				closePresets();
			}));
			presetControls.add(new Btn(p[0] + p[2] - 50, y, 44, 14, "Delete", () -> {
				PackMixer.deletePreset(name);
				openPresets();
			}));
			y += 17;
		}
		if (PackMixer.get().presets.isEmpty()) {
			presetControls.add(new Label(p[0] + 6, y + 3, "No presets yet", Ui.DARK_GRAY));
		}
		presetControls.add(new Btn(p[0] + p[2] - 50, p[1] + p[3] - 20, 44, 14, "Close", this::closePresets));
	}

	private void closePresets() {
		presetsOpen = false;
		presetControls.clear();
		if (presetName != null) {
			removeWidget(presetName);
			presetName = null;
		}
	}

	// ------------------------------------------------------------------ input

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (presetsOpen) {
			if (presetName != null && presetName.isMouseOver(mx, my)) {
				setFocused(presetName);
				return super.mouseClicked(event, doubleClick);
			}
			for (Control control : List.copyOf(presetControls)) {
				if (control.contains(mx, my)) {
					control.click(mx, my, event.button());
					return true;
				}
			}
			int[] p = presetPanel();
			if (mx < p[0] || mx > p[0] + p[2] || my < p[1] || my > p[1] + p[3]) {
				closePresets();
			}
			return true;
		}
		for (Control control : List.copyOf(controls)) {
			if (control.contains(mx, my)) {
				setFocused(null);
				control.click(mx, my, event.button());
				return true;
			}
		}
		// List rows
		int listTop = TOP + 20;
		if (mx < LIST_W && my >= listTop && my < this.height - BOTTOM) {
			int row = (int) ((my - listTop) / ROW_H);
			int index = listScroll + row;
			if (row < visibleRows() && index < rows.size() && rows.get(index) instanceof Entry entry) {
				if (!entry.name().equals(selectedName)) {
					selectedName = entry.name();
					inspectSource = null;
					gridScroll = 0;
				}
			}
			setFocused(null);
			return true;
		}
		// Grid cells: a click picks that pack
		Entry entry = selected();
		if (entry != null) {
			List<PackMixer.Source> sources = PackMixer.sourcesFor(entry.main());
			for (int i = 0; i < sources.size(); i++) {
				int[] c = cell(i);
				if (c != null && mx >= c[0] && mx < c[0] + CELL && my >= c[1] && my < c[1] + CELL + 10) {
					inspectSource = sources.get(i).id();
					pick(entry, inspectSource);
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** Pixel position of grid cell i, or null when scrolled out of view. */
	public int[] cell(int i) {
		int left = LIST_W + 8;
		int right = this.width - INSPECT_W - 6;
		int perRow = Math.max(1, (right - left) / (CELL + 6));
		int row = i / perRow - gridScroll;
		int y = TOP + 32 + row * (CELL + 16);
		if (row < 0 || y + CELL + 10 > this.height - BOTTOM) {
			return null;
		}
		return new int[] {left + (i % perRow) * (CELL + 6), y};
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (mx < LIST_W) {
			listScroll = Math.clamp(listScroll - (int) Math.signum(sy) * 3, 0, Math.max(0, rows.size() - visibleRows()));
		} else {
			gridScroll = Math.max(0, gridScroll - (int) Math.signum(sy));
		}
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (presetsOpen && event.key() == InputConstants.KEY_ESCAPE) {
			closePresets();
			return true;
		}
		return super.keyPressed(event);
	}

	// ------------------------------------------------------------------ drawing

	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		g.fill(0, 0, this.width, this.height, 0xF0141414);
		g.fill(0, 0, this.width, TOP, 0xFF101010);
		g.fill(0, TOP, LIST_W, this.height - BOTTOM, Ui.SIDEBAR);
		g.fill(this.width - INSPECT_W, TOP, this.width, this.height - BOTTOM, Ui.SIDEBAR);
		g.fill(0, this.height - BOTTOM, this.width, this.height, 0xFF101010);
		g.fill(0, TOP, this.width, TOP + 1, 0xFF303030);
		g.fill(0, this.height - BOTTOM, this.width, this.height - BOTTOM + 1, 0xFF303030);

		drawList(g, mouseX, mouseY);
		drawGrid(g, mouseX, mouseY);
		drawInspector(g);
		boolean popup = presetsOpen;
		for (Control control : controls) {
			control.draw(g, !popup && control.contains(mouseX, mouseY));
		}
		if (Minecraft.getInstance().gui.overlay() != null) {
			PackMixer.forgetActive(); // packs are reloading
		}
		if (status.isEmpty() && PackMixer.unapplied()) {
			String note = "Not applied: press Apply, or close";
			g.text(font, note, this.width - 70 - font.width(note), this.height - BOTTOM + 6, Ui.GOLD, true);
		}
		if (!status.isEmpty()) {
			int sw = font.width(status);
			g.text(font, status, this.width - 70 - sw, this.height - BOTTOM + 6,
					status.startsWith("Applied") ? Ui.GREEN : status.startsWith("Could") ? Ui.RED : Ui.GOLD, true);
		}
		if (presetsOpen) {
			int[] p = presetPanel();
			g.fill(0, 0, this.width, this.height, 0x80000000);
			g.fill(p[0], p[1], p[0] + p[2], p[1] + p[3], 0xF0181818);
			g.fill(p[0], p[1], p[0] + p[2], p[1] + 1, Ui.BORDER);
			g.text(font, "Presets: save or load all your picks", p[0] + 6, p[1] + 6, Ui.GOLD, true);
			for (Control control : presetControls) {
				control.draw(g, control.contains(mouseX, mouseY));
			}
		}
	}

	private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		int top = TOP + 20;
		Entry current = selected();
		for (int i = 0; i < visibleRows() && listScroll + i < rows.size(); i++) {
			int y = top + i * ROW_H;
			if (!(rows.get(listScroll + i) instanceof Entry entry)) {
				String heading = ((String) rows.get(listScroll + i)).toUpperCase(Locale.ROOT);
				g.text(font, heading, 6, y + 7, Ui.GOLD, false);
				g.fill(10 + font.width(heading), y + 11, LIST_W - 6, y + 12, 0x40FFAA00);
				continue;
			}
			boolean on = entry == current;
			if (on) {
				g.fill(0, y, LIST_W, y + ROW_H, 0xFF1E4A1E);
				g.fill(0, y, 2, y + ROW_H, Ui.GREEN);
			} else if (!presetsOpen && mouseX < LIST_W && mouseY >= y && mouseY < y + ROW_H) {
				g.fill(0, y, LIST_W, y + ROW_H, 0x30FFFFFF);
			}
			// The texture really used: your pick, or what your enabled packs give now.
			String picked = PackMixer.pick(entry.main());
			PackMixer.Img icon = PackMixer.image(picked, entry.main());
			Ui.picture(g, icon, PackMixer.frameHeight(picked, entry.main(), icon), 4, y + 1, 16);
			PackMixer.Source source = PackMixer.source(picked);
			boolean explicit = PackMixer.explicitPick(entry.main()) != null;
			String from = PackMixer.sourceName(picked, entry.main());
			g.text(font, Ui.fit(entry.name(), LIST_W - 26), 23, y + 1, on ? Ui.WHITE : 0xFFDDDDDD, false);
			g.text(font, Ui.fit(explicit || picked.equals(PackMixer.VANILLA) || picked.equals(PackMixer.OWN) ? from : from + " (enabled)", LIST_W - 26), 23, y + 10,
					explicit ? Ui.GREEN : Ui.DARK_GRAY, false);
		}
		if (shown.isEmpty()) {
			g.text(font, tab == Ui.Tab.ALL ? "None of your packs" : "Nothing matches", 6, top + 4, Ui.DARK_GRAY, false);
			if (tab == Ui.Tab.ALL) {
				g.text(font, "change any texture.", 6, top + 14, Ui.DARK_GRAY, false);
				g.text(font, "Add packs with", 6, top + 30, Ui.DARK_GRAY, false);
				g.text(font, "Main packs, then Rescan.", 6, top + 40, Ui.DARK_GRAY, false);
			}
		}
	}

	private void drawGrid(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Entry entry = selected();
		int left = LIST_W + 8;
		if (entry == null) {
			g.text(font, "Put packs in your resourcepacks folder,", left, TOP + 8, Ui.GRAY, true);
			g.text(font, "then press Rescan.", left, TOP + 18, Ui.GRAY, true);
			return;
		}
		List<PackMixer.Source> sources = PackMixer.sourcesFor(entry.main());
		g.text(font, entry.name(), left, TOP + 5, Ui.WHITE, true);
		g.text(font, sources.size() + " pack" + (sources.size() == 1 ? "" : "s") + " \u00b7 click one to use it",
				left, TOP + 16, Ui.DARK_GRAY, false);
		String picked = PackMixer.pick(entry.main());
		String inspected = inspected(entry);
		String hovered = null;
		for (int i = 0; i < sources.size(); i++) {
			int[] c = cell(i);
			if (c == null) {
				continue;
			}
			PackMixer.Source source = sources.get(i);
			boolean on = source.id().equals(picked);
			boolean hover = !presetsOpen && mouseX >= c[0] && mouseX < c[0] + CELL && mouseY >= c[1] && mouseY < c[1] + CELL + 10;
			Ui.box(g, c[0], c[1], CELL, CELL, on ? 0xFF2E6B2E : hover ? Ui.BUTTON_HOVER : Ui.CELL_BG);
			if (source.id().equals(inspected)) {
				g.outline(c[0] - 1, c[1] - 1, CELL + 2, CELL + 2, Ui.WHITE);
			}
			PackMixer.Img cellImg = PackMixer.image(source.id(), entry.main());
			Ui.picture(g, cellImg, PackMixer.frameHeight(source.id(), entry.main(), cellImg), c[0] + 5, c[1] + 5, CELL - 10);
			if (on) {
				g.fill(c[0] + CELL - 9, c[1] + 2, c[0] + CELL - 2, c[1] + 9, Ui.GREEN);
			}
			String label = Ui.fit(PackMixer.sourceName(source.id(), entry.main()), CELL + 4);
			g.text(font, label, c[0] + (CELL - font.width(label)) / 2, c[1] + CELL + 2, on ? Ui.WHITE : Ui.GRAY, false);
			if (hover) {
				hovered = PackMixer.sourceName(source.id(), entry.main()) + (on && PackMixer.explicitPick(entry.main()) == null && !source.id().equals(PackMixer.VANILLA) && !source.id().equals(PackMixer.OWN) ? " (enabled in Main packs)" : "");
			}
		}
		if (hovered != null) {
			int tw = font.width(hovered);
			int tx = Math.min(mouseX + 8, this.width - tw - 6);
			int ty = mouseY - 14;
			g.fill(tx - 3, ty - 3, tx + tw + 3, ty + 11, 0xF0000000);
			g.outline(tx - 3, ty - 3, tw + 6, 14, Ui.BORDER);
			g.text(font, hovered, tx, ty, Ui.WHITE, false);
		}
	}

	private void drawInspector(GuiGraphicsExtractor g) {
		int x = this.width - INSPECT_W + 6;
		g.text(font, "INSPECTOR", x, TOP + 5, Ui.GOLD, true);
		Entry entry = selected();
		if (entry == null) {
			return;
		}
		String sourceId = inspected(entry);
		PackMixer.Source source = PackMixer.source(sourceId);
		int size = Math.min(80, INSPECT_W - 12);
		Ui.checker(g, x, TOP + 16, size, size, 8);
		PackMixer.Img img = PackMixer.image(sourceId, entry.main());
		Ui.picture(g, img, PackMixer.frameHeight(sourceId, entry.main(), img), x, TOP + 16, size);
		int ty = TOP + 16 + size + 2;
		g.text(font, Ui.fit(PackMixer.sourceName(sourceId, entry.main()), INSPECT_W - 12), x, ty, Ui.WHITE, false);
		if (img != null) {
			g.text(font, img.w + "x" + img.h + (sourceId.equals(PackMixer.VANILLA) ? " Minecraft's own" : ""), x, ty + 9,
					Ui.DARK_GRAY, false);
		}
		if (entry.textures().size() > 1) {
			g.text(font, "+" + (entry.textures().size() - 1) + " linked texture" + (entry.textures().size() > 2 ? "s" : ""),
					x, TOP + 176, Ui.DARK_GRAY, false);
		}
	}

	/** Closing the window builds your changes, so you don't have to remember Apply. */
	@Override
	public void onClose() {
		if (PackMixer.unapplied()) {
			PackMixer.apply();
		}
		super.onClose();
	}

	public static void resetForTests() {
		selectedName = null;
		inspectSource = null;
		UNDO.clear();
	}

	public static void select(String name) {
		selectedName = name;
		inspectSource = null;
	}
}
