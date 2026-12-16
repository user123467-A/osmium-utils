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
 * Pick, item by item, which of your packs each texture comes from. Gear shows the
 * usual fighting gear, Textures every texture any of your packs changes. Apply
 * builds the mix and reloads.
 */
public class PackMixerScreen extends Screen {
	private static final int TOP = Ui.HEADER + Ui.GAP;
	private static final int LIST_W = 134;
	/** Left edge of the part with the picked texture and the packs that have it. */
	private static final int MAIN_X = Ui.GAP + LIST_W + Ui.GAP;
	private static final int LIST_TOP = TOP + 22;
	private static final int TILE = 21;
	private static final int TILES = (LIST_W - 8) / TILE;
	private static final int CARD_H = 36;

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
	/** What the list shows: a heading (String) before each group, then rows of entries (several tiles, or one name). */
	private List<Object> rows = new ArrayList<>();
	private static final Deque<Map<String, String>> UNDO = new ArrayDeque<>();
	private static String selectedName;
	private EditBox search;
	private int listScroll;
	private int cardScroll;
	/** The pack under the mouse: shown big until you move away. */
	private String hoverSource;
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
		ItemStack icon = null;
		if (spec.startsWith("#")) {
			int colon = spec.indexOf(':');
			name = spec.substring(1, colon);
			String first = name.substring(0, name.indexOf(' ') < 0 ? name.length() : name.indexOf(' ')).toLowerCase(Locale.ROOT);
			if (name.endsWith(" worn")) {
				icon = itemIcon(first.equals("elytra") ? first : first + "_chestplate");
			}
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
			icon = itemIcon(id);
			name = item == null ? PackMixer.prettyName(parts[0]) : new ItemStack(item).getHoverName().getString();
		}
		if (PackMixer.sourcesFor(parts[0]).isEmpty()) {
			return null;
		}
		return new Entry(name, List.of(parts), icon != null ? icon : iconFor(parts[0]), heading);
	}

	private static ItemStack iconFor(String texture) {
		String folder = PackMixer.folder(texture);
		if (!folder.equals("item") && !folder.equals("block")) {
			return ItemStack.EMPTY;
		}
		return itemIcon(texture.substring(texture.lastIndexOf('/') + 1).replace(".png", ""));
	}

	private static ItemStack itemIcon(String name) {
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
		List<Entry> row = null;
		for (Entry entry : shown) {
			if (!entry.heading().equals(heading)) {
				heading = entry.heading();
				rows.add(heading);
				row = null;
			}
			if (row == null || row.size() >= (tiles() ? TILES : 1)) {
				row = new ArrayList<>();
				rows.add(row);
			}
			row.add(entry);
		}
		listScroll = Math.clamp(listScroll, 0, maxListScroll());
	}

	/** Gear is a chest of item icons; Textures has too many look-alikes for that, so it lists names. */
	private boolean tiles() {
		return tab == Ui.Tab.PVP;
	}

	private int rowHeight(Object row) {
		return row instanceof String ? 15 : tiles() ? TILE : 18;
	}

	private int listBottom() {
		return this.height - Ui.FOOTER - Ui.GAP - 3;
	}

	/** The first row to show so that the last one is just in view. */
	private int maxListScroll() {
		int room = listBottom() - LIST_TOP;
		int first = rows.size();
		while (first > 0 && (room -= rowHeight(rows.get(first - 1))) >= 0) {
			first--;
		}
		return Math.min(first, Math.max(0, rows.size() - 1));
	}

	private interface EntryAt {
		void at(Entry entry, int x, int y, int w, int h);
	}

	/** Goes over the entries in view with where each one is. */
	private void eachShown(EntryAt action, java.util.function.ObjIntConsumer<String> headings) {
		int y = LIST_TOP;
		for (int i = listScroll; i < rows.size(); i++) {
			Object row = rows.get(i);
			int h = rowHeight(row);
			if (y + h > listBottom()) {
				break;
			}
			if (row instanceof String heading) {
				headings.accept(heading, y);
			} else {
				int x = Ui.GAP + 4;
				int w = tiles() ? TILE : LIST_W - 8;
				for (Object entry : (List<?>) row) {
					action.at((Entry) entry, x, y, w, h);
					x += w;
				}
			}
			y += h;
		}
	}

	private Entry entryAt(double mx, double my) {
		Entry[] found = new Entry[1];
		eachShown((entry, x, y, w, h) -> {
			if (mx >= x && mx < x + w && my >= y && my < y + h) {
				found[0] = entry;
			}
		}, (heading, y) -> {
		});
		return found[0];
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
		Ui.tabs(controls, this.width, tab);

		search = new EditBox(font, Ui.GAP + 4, TOP + 4, LIST_W - 8, 13, Component.literal("Search"));
		search.setHint(Component.literal(tiles() ? "Find an item" : "Find a texture").withStyle(s -> s.withColor(Ui.DARK_GRAY & 0xFFFFFF)));
		search.setResponder(v -> filter());
		addRenderableWidget(search);

		// Next to the big picture
		int bx = MAIN_X + 8 + preview() + 8;
		int bw = Math.min(100, (this.width - Ui.GAP - 8 - bx - 4) / 2);
		int top = TOP + 8 + preview() - 14;
		controls.add(new Btn(bx, top, bw, 14, "Edit texture", this::editPicked));
		controls.add(new Btn(bx + bw + 4, top, bw, 14, "Use vanilla", () -> {
			Entry entry = selected();
			if (entry != null) {
				pick(entry, PackMixer.VANILLA);
			}
		}));

		// Bottom strip
		int by = this.height - Ui.FOOTER + 2;
		controls.add(new Btn(Ui.GAP, by, 62, 14, "Main packs", this::openMainPacks));
		controls.add(new Btn(Ui.GAP + 65, by, 50, 14, "Presets", this::openPresets));
		controls.add(new Btn(Ui.GAP + 118, by, 44, 14, "Rescan", () -> {
			PackMixer.rescan();
			status = "Found " + PackMixer.packCount() + " packs";
			rebuildWidgets();
		}));
		controls.add(new Btn(Ui.GAP + 165, by, 34, 14, () -> "Undo", () -> false, this::undo));
		controls.add(new Btn(this.width - Ui.GAP - 60, by, 60, 14, () -> "Apply", PackMixer::unapplied, this::applyMix));
		if (presetsOpen) {
			openPresets();
		}
	}

	/** Size of the big picture. */
	private int preview() {
		return Math.clamp(this.height / 5, 48, 96);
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

	private void editPicked() {
		Entry entry = selected();
		if (entry == null) {
			return;
		}
		TextureEditorScreen editor = new TextureEditorScreen();
		editor.openTexture(entry.main(), PackMixer.pick(entry.main()));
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
		search.visible = false; // it would show through
		presetControls.clear();
		int[] p = presetPanel();
		if (presetName != null) {
			removeWidget(presetName);
		}
		presetName = new EditBox(font, p[0] + 6, p[1] + 20, p[2] - 60, 14, Component.literal("Name"));
		presetName.setHint(Component.literal("Name for your picks").withStyle(s -> s.withColor(Ui.DARK_GRAY & 0xFFFFFF)));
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
		search.visible = true;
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
		Entry clicked = entryAt(mx, my);
		if (clicked != null) {
			if (!clicked.name().equals(selectedName)) {
				selectedName = clicked.name();
				cardScroll = 0;
			}
			setFocused(null);
			return true;
		}
		// Pack cards: a click uses that pack
		Entry entry = selected();
		if (entry != null) {
			List<PackMixer.Source> sources = PackMixer.sourcesFor(entry.main());
			for (int i = 0; i < sources.size(); i++) {
				if (onCard(i, mx, my)) {
					pick(entry, sources.get(i).id());
					return true;
				}
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private int cardColumns() {
		return Math.max(1, (this.width - Ui.GAP - 8 - MAIN_X - 8 + 4) / 128);
	}

	private int cardW() {
		int columns = cardColumns();
		return (this.width - Ui.GAP - 8 - MAIN_X - 8 - (columns - 1) * 4) / columns;
	}

	/** Pixel position of pack card i, or null when scrolled out of view. */
	public int[] cell(int i) {
		int row = i / cardColumns() - cardScroll;
		int y = TOP + 8 + preview() + 6 + row * (CARD_H + 4);
		if (row < 0 || y + CARD_H > this.height - Ui.FOOTER - Ui.GAP - 2) {
			return null;
		}
		return new int[] {MAIN_X + 8 + i % cardColumns() * (cardW() + 4), y};
	}

	private boolean onCard(int i, double mx, double my) {
		int[] c = cell(i);
		return c != null && mx >= c[0] && mx < c[0] + cardW() && my >= c[1] && my < c[1] + CARD_H;
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (mx < MAIN_X) {
			listScroll = Math.clamp(listScroll - (int) Math.signum(sy) * (tiles() ? 1 : 3), 0, maxListScroll());
		} else {
			Entry entry = selected();
			int count = entry == null ? 0 : PackMixer.sourcesFor(entry.main()).size();
			int cardRows = (count + cardColumns() - 1) / cardColumns();
			int fit = Math.max(1, (this.height - Ui.FOOTER - Ui.GAP - 2 - (TOP + 8 + preview() + 6) + 4) / (CARD_H + 4));
			cardScroll = Math.clamp(cardScroll - (int) Math.signum(sy), 0, Math.max(0, cardRows - fit));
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
		g.fill(0, 0, this.width, this.height, Ui.BACK);
		g.fill(0, 0, this.width, Ui.HEADER, Ui.PANEL);
		int panelH = this.height - Ui.FOOTER - Ui.GAP - TOP;
		Ui.panel(g, Ui.GAP, TOP, LIST_W, panelH);
		Ui.panel(g, MAIN_X, TOP, this.width - Ui.GAP - MAIN_X, panelH);
		int picks = PackMixer.get().picks.size();
		String count = PackMixer.packCount() + " packs, " + picks + (picks == 1 ? " pick" : " picks");
		if (this.width > 360) {
			g.text(font, count, this.width - Ui.GAP - font.width(count), 6, Ui.DARK_GRAY, false);
		}

		drawCards(g, mouseX, mouseY);
		drawPicked(g);
		boolean popup = presetsOpen;
		for (Control control : controls) {
			control.draw(g, !popup && control.contains(mouseX, mouseY));
		}
		if (Minecraft.getInstance().gui.overlay() != null) {
			PackMixer.forgetActive(); // packs are reloading
		}
		String note = !status.isEmpty() ? status : PackMixer.unapplied() ? "Apply or close to use it" : "";
		if (!note.isEmpty()) {
			note = Ui.fit(note, this.width - Ui.GAP * 2 - 60 - 199 - 12);
			g.text(font, note, this.width - Ui.GAP - 66 - font.width(note), this.height - Ui.FOOTER + 5,
					status.startsWith("Applied") ? Ui.OK : status.startsWith("Could") ? Ui.RED : Ui.WARN, false);
		}
		drawList(g, mouseX, mouseY);
		if (presetsOpen) {
			int[] p = presetPanel();
			g.fill(0, 0, this.width, this.height, 0x80000000);
			Ui.panel(g, p[0], p[1], p[2], p[3]);
			Ui.panel(g, p[0], p[1], p[2], p[3]); // twice, so nothing behind it shows
			Ui.heading(g, "Presets: save or load all your picks", p[0] + 6, p[1] + 6);
			for (Control control : presetControls) {
				control.draw(g, control.contains(mouseX, mouseY));
			}
		}
	}

	private void drawList(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		Entry current = selected();
		Entry hovered = presetsOpen ? null : entryAt(mouseX, mouseY);
		eachShown((entry, x, y, w, h) -> {
			boolean on = entry == current;
			boolean explicit = PackMixer.explicitPick(entry.main()) != null;
			if (tiles()) {
				Ui.box(g, x, y, w - 1, h - 1, on ? Ui.BUTTON_ACTIVE : entry == hovered ? Ui.BUTTON_HOVER : Ui.CELL_BG);
				if (!presetsOpen) {
					g.item(entry.icon(), x + 2, y + 2); // older versions draw items on top of everything
				}
				if (explicit) {
					g.fill(x + 2, y + h - 3, x + w - 3, y + h - 2, Ui.ACCENT); // you picked a pack for it
				}
				return;
			}
			if (on || entry == hovered) {
				Ui.box(g, x, y, w, h - 1, on ? Ui.BUTTON_ACTIVE : Ui.CELL_BG);
			}
			// The texture really used: your pick, or what your enabled packs give now.
			String picked = PackMixer.pick(entry.main());
			PackMixer.Img icon = PackMixer.image(picked, entry.main());
			Ui.picture(g, icon, PackMixer.frameHeight(picked, entry.main(), icon), x + 1, y, 16);
			g.text(font, Ui.fit(entry.name(), w - 24), x + 20, y + 5, explicit ? Ui.ACCENT : on ? Ui.WHITE : Ui.GRAY, false);
		}, (heading, y) -> Ui.heading(g, heading, Ui.GAP + 4, y + 4));
		if (shown.isEmpty()) {
			String[] lines = tab == Ui.Tab.ALL && (search == null || search.getValue().isBlank())
					? new String[] {"No pack here changes", "a texture yet.", "", "Add some with Main", "packs, then Rescan."}
					: new String[] {"Nothing found"};
			for (int i = 0; i < lines.length; i++) {
				g.text(font, lines[i], Ui.GAP + 6, LIST_TOP + 4 + i * 10, Ui.DARK_GRAY, false);
			}
		}
		if (hovered != null) {
			String picked = PackMixer.pick(hovered.main());
			Ui.tip(g, hovered.name() + ": " + PackMixer.sourceName(picked, hovered.main()), mouseX, mouseY, this.width);
		}
	}

	/** One card per pack that has the texture: its picture, its name, and a mark on the one in use. */
	private void drawCards(GuiGraphicsExtractor g, int mouseX, int mouseY) {
		hoverSource = null;
		Entry entry = selected();
		if (entry == null) {
			g.text(font, "Put packs in your resourcepacks", MAIN_X + 8, TOP + 8, Ui.GRAY, false);
			g.text(font, "folder, then press Rescan.", MAIN_X + 8, TOP + 18, Ui.GRAY, false);
			return;
		}
		List<PackMixer.Source> sources = PackMixer.sourcesFor(entry.main());
		String picked = PackMixer.pick(entry.main());
		int w = cardW();
		for (int i = 0; i < sources.size(); i++) {
			int[] c = cell(i);
			if (c == null) {
				continue;
			}
			String id = sources.get(i).id();
			boolean on = id.equals(picked);
			boolean hover = !presetsOpen && onCard(i, mouseX, mouseY);
			if (hover) {
				hoverSource = id;
			}
			if (on) {
				Ui.box(g, c[0] - 1, c[1] - 1, w + 2, CARD_H + 2, Ui.ACCENT);
			}
			Ui.box(g, c[0], c[1], w, CARD_H, hover ? Ui.BUTTON_HOVER : on ? Ui.BUTTON : Ui.CELL_BG);
			PackMixer.Img img = PackMixer.image(id, entry.main());
			Ui.picture(g, img, PackMixer.frameHeight(id, entry.main(), img), c[0] + 2, c[1] + 2, CARD_H - 4);
			int tx = c[0] + CARD_H + 2;
			int tw = w - CARD_H - 6;
			g.text(font, Ui.fit(PackMixer.sourceName(id, entry.main()), tw), tx, c[1] + 9, Ui.WHITE, false);
			// Not your pick but shown as used: it comes from a pack you have on in Main packs.
			boolean enabled = on && PackMixer.explicitPick(entry.main()) == null && !id.equals(PackMixer.VANILLA) && !id.equals(PackMixer.OWN);
			g.text(font, Ui.fit(enabled ? "On in Main packs" : on ? "In use" : "Click to use", tw), tx, c[1] + 20,
					on ? Ui.ACCENT : Ui.DARK_GRAY, false);
		}
	}

	/** The big picture on top: the pack in use, or the one under the mouse. */
	private void drawPicked(GuiGraphicsExtractor g) {
		Entry entry = selected();
		if (entry == null) {
			return;
		}
		String id = hoverSource != null ? hoverSource : PackMixer.pick(entry.main());
		int x = MAIN_X + 8;
		int y = TOP + 8;
		int size = preview();
		Ui.checker(g, x, y, size, size, 8);
		PackMixer.Img img = PackMixer.image(id, entry.main());
		Ui.picture(g, img, PackMixer.frameHeight(id, entry.main(), img), x, y, size);
		int tx = x + size + 8;
		int tw = this.width - Ui.GAP - 8 - tx;
		g.text(font, Ui.fit(entry.name(), tw), tx, y, Ui.WHITE, false);
		int linked = entry.textures().size() - 1;
		g.text(font, Ui.fit("From " + PackMixer.sourceName(id, entry.main()), tw), tx, y + 11, Ui.ACCENT, false);
		g.text(font, (img == null ? "" : img.w + "x" + img.h) + (linked > 0 ? ", +" + linked + " linked" : ""),
				tx, y + 22, Ui.DARK_GRAY, false);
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
		UNDO.clear();
	}

	public static void select(String name) {
		selectedName = name;
	}
}
