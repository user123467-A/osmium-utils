plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter active "26.3-fabric"

apply(from = "bundle.gradle.kts")

stonecutter parameters {
    val (version, loader) = current.project.split('-', limit = 2)
    properties { tags(version, loader) }
    constants { match(loader, "fabric", "neoforge") }

    // The source is written for 26.3. These rewrite the built copy for other versions. Each runs one way only:
    // the reverse pattern never matches, so a version where a rule is off keeps the 26.3 text untouched.
    replacements {
        val never = "(?!)" to ""
        fun swap(on: Boolean, from: String, to: String) =
            regex(on) { replace(Regex.escape(from) to Regex.escapeReplacement(to), never) }
        fun swapRegex(on: Boolean, from: String, to: String) =
            regex(on) { replace(from to to, never) }

        // 26.4: screens read the mouse from the graphics object instead of getting it passed in.
        val v264 = current.parsed >= "26.4"
        swapRegex(
            v264,
            "public void (extractRenderState|extractBackground)\\(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta\\) \\{",
            "public void \$1(GuiGraphicsExtractor g) { int mouseX = g.mouseX(), mouseY = g.mouseY(); float delta = g.partialTicks();",
        )
        swapRegex(v264, "super\\.(extractRenderState|extractBackground)\\(g, mouseX, mouseY, delta\\)", "super.\$1(g)")
        // 26.4: widget visibility is private.
        swapRegex(v264, "(\\w+)\\.visible = (true|false);", "\$1.setVisible(\$2);")
        swap(v264, "button.visible &&", "button.isVisible() &&")
        swap(v264, "component.visit((style, whole)", "component.visitUnbounded((style, whole)")

        // Before 26.3.
        val pre263 = current.parsed < "26.3"
        swap(pre263, "InputConstants.Type.KEYBOARD", "InputConstants.Type.KEYSYM")
        swap(pre263 && current.parsed >= "1.21.9", "InputConstants.isKeyDown(InputConstants.",
            "InputConstants.isKeyDown(net.minecraft.client.Minecraft.getInstance().getWindow(), InputConstants.")
        swap(current.parsed < "1.21.9", "InputConstants.isKeyDown(InputConstants.",
            "InputConstants.isKeyDown(net.minecraft.client.Minecraft.getInstance().getWindow().getWindow(), InputConstants.")
        // Loot conditions weren't holders.
        swap(pre263, "Optional<Holder<LootItemCondition>> requirements", "Optional<LootItemCondition> requirements")
        swap(pre263, "requirements.get().value()", "requirements.get()")
        swap(pre263, "inverted.term().value()", "inverted.term()")
        // Packs opened as a single PackResources.
        swap(pre263, "mc.getVanillaPackResources().fullResources()", "mc.getVanillaPackResources()")
        swap(pre263, "pack.open().findFirst().orElse(null)", "pack.open()")
        // No per-item swing animation.
        swap(pre263, "mc.player.swing(InteractionHand.MAIN_HAND, stack.getAttackAnimation(), false);",
            "mc.player.swing(InteractionHand.MAIN_HAND);")

        // Before 26.2.
        val pre262 = current.parsed < "26.2"
        // Screens were opened on Minecraft itself, not on gui.
        swap(pre262, ".gui.screen()", ".screen")
        swap(pre262, ".gui.setScreen(", ".setScreen(")
        swap(pre262, "gui.overlay()", "getOverlay()")
        swap(pre262, "mc.gui.hud.isHidden()", "mc.options.hideGui")
        // The HUD class was Gui.
        swap(pre262, "import net.minecraft.client.gui.Hud;", "import net.minecraft.client.gui.Gui;")
        swap(pre262, "@Mixin(Hud.class)", "@Mixin(Gui.class)")
        // Gizmos, Fabric's world event and the predicate package had other names.
        swap(pre262, "collectPerFrameRenderThreadGizmos()", "collectPerFrameGizmos()")
        swap(pre262, "rendering.v1.level.LevelExtractionEvents;", "rendering.v1.level.LevelRenderEvents;")
        swap(pre262, "LevelExtractionEvents.END_EXTRACTION", "LevelRenderEvents.END_EXTRACTION")
        val v1211to262 = pre262 && current.parsed >= "1.21.11"
        swap(v1211to262, "net.minecraft.advancements.predicates.", "net.minecraft.advancements.criterion.")
        swap(v1211to262, "weapon.getDamageSource(player)",
            "weapon.getDamageSource(player, () -> player.damageSources().playerAttack(player))")
        swap(pre262 && current.parsed >= "1.21.2", "WorldPresets::createTestWorldDimensions", "WorldPresets::createFlatWorldDimensions")

        // Before 26.1 (1.21.x): the GUI drawing class was GuiGraphics, and "extract" methods were "render".
        val pre261 = current.parsed < "26.1"
        swap(pre261, "GuiGraphicsExtractor", "GuiGraphics")
        swapRegex(pre261, "\\b(g|graphics)\\.text\\(", "\$1.drawString(")
        swapRegex(pre261, "\\b(g|graphics)\\.centeredText\\(", "\$1.drawCenteredString(")
        val v1219to1210 = current.parsed >= "1.21.9" && current.parsed < "1.21.11"
        swapRegex(pre261 && !v1219to1210, "\\b(g|graphics)\\.outline\\(", "\$1.renderOutline(")
        swapRegex(v1219to1210, "\\b(g|graphics)\\.outline\\(", "\$1.submitOutline(")
        swap(v1219to1210, "event.hasControlDownWithQuirk()", "event.hasControlDown()")
        swap(pre261, "void extractRenderState(", "void render(")
        swap(pre261, "super.extractRenderState(", "super.render(")
        swap(pre261, "void extractBackground(", "void renderBackground(")
        swap(pre261, "super.extractBackground(", "super.renderBackground(")
        swap(pre261, "InventoryScreen.extractEntityInInventoryFollowsMouse(", "InventoryScreen.renderEntityInInventoryFollowsMouse(")
        swap(pre261, "\"extractSlot\"", "\"renderSlot\"")
        swap(pre261, "\"extractCrosshair\"", "\"renderCrosshair\"")
        swapRegex(pre261, "sendOverlayMessage\\((.*)\\);", "displayClientMessage(\$1, true);")
        swap(pre261, "\"handleContainerInput\"", "\"handleInventoryMouseClick\"")
        swap(pre261, "ContainerInput", "ClickType")

        // Before 1.21.11: Identifier was ResourceLocation; predicates were in "critereon".
        val pre1211 = current.parsed < "1.21.11"
        swapRegex(pre1211, "\\bIdentifier\\b", "ResourceLocation")
        swap(pre1211, "net.minecraft.advancements.predicates.", "net.minecraft.advancements.critereon.")
        swap(pre1211 && current.parsed >= "1.21.2", "weapon.getDamageSource(player)", "java.util.Objects.requireNonNullElseGet(" +
            "weapon.getItem().getDamageSource(player), () -> player.damageSources().playerAttack(player))")
        swap(pre1211, "mc.debugEntries.isOverlayVisible()", "mc.getDebugOverlay().showDebugScreen()")
        // Keys had no sort order inside their category.
        swapRegex(pre1211, ", category, \\d\\)\\);", ", category));")
        swapRegex(pre1211, ", KeyCategory\\.get\\(\\), \\d\\)\\);", ", KeyCategory.get()));")

        // Before 1.21.9: no input event objects (platform.MouseButtonEvent / KeyEvent stand in), and
        // key categories were plain translation keys.
        val pre1219 = current.parsed < "1.21.9"
        swap(pre1219, "import net.minecraft.client.input.MouseButtonEvent;", "import platform.MouseButtonEvent;")
        swap(pre1219, "import net.minecraft.client.input.KeyEvent;", "import platform.KeyEvent;")
        swap(pre1219, "public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {",
            "public boolean mouseClicked(double mouseX0, double mouseY0, int button0) { " +
            "MouseButtonEvent event = new MouseButtonEvent(mouseX0, mouseY0, button0); boolean doubleClick = false;")
        swap(pre1219, "super.mouseClicked(event, doubleClick)", "super.mouseClicked(event.x(), event.y(), event.button())")
        swap(pre1219, "public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {",
            "public boolean mouseDragged(double mouseX0, double mouseY0, int button0, double dx, double dy) { " +
            "MouseButtonEvent event = new MouseButtonEvent(mouseX0, mouseY0, button0);")
        swap(pre1219, "super.mouseDragged(event, dx, dy)", "super.mouseDragged(event.x(), event.y(), event.button(), dx, dy)")
        swap(pre1219, "public boolean mouseReleased(MouseButtonEvent event) {",
            "public boolean mouseReleased(double mouseX0, double mouseY0, int button0) { " +
            "MouseButtonEvent event = new MouseButtonEvent(mouseX0, mouseY0, button0);")
        swap(pre1219, "super.mouseReleased(event)", "super.mouseReleased(event.x(), event.y(), event.button())")
        swap(pre1219, "public boolean keyPressed(KeyEvent event) {",
            "public boolean keyPressed(int key0, int scancode0, int modifiers0) { " +
            "KeyEvent event = new KeyEvent(key0, scancode0, modifiers0);")
        swap(pre1219, "super.keyPressed(event)", "super.keyPressed(event.key(), event.scancode(), event.modifiers())")
        swap(pre1219, "KeyMapping.Category category = KeyCategory.get();", "String category = KeyCategory.get();")
        swapRegex(pre1219, "new FontDescription\\.Resource\\(\\w+\\.parse\\(FONTS\\[font\\]\\)\\)", "ResourceLocation.parse(FONTS[font])")
        swap(pre1219, "import net.minecraft.network.chat.FontDescription;", "")
        swap(pre1219, "getProfile().name()", "getProfile().getName()")
        swapRegex(pre1219, "new ChatScreen\\((\\w+), false\\)", "new ChatScreen(\$1)")

        // Before 1.21.6.
        val pre1216 = current.parsed < "1.21.6"
        swap(pre1216, "g.setTooltipForNextFrame(", "g.renderTooltip(")
        swap(pre1216, "SharedConstants.getCurrentVersion().packVersion(", "SharedConstants.getCurrentVersion().getPackVersion(")

        // The GUI pose was a 3D PoseStack (code that already passes three values is left alone).
        swapRegex(pre1216, "\\bg\\.pose\\(\\)\\.pushMatrix\\(\\)", "g.pose().pushPose()")
        swapRegex(pre1216, "\\bg\\.pose\\(\\)\\.popMatrix\\(\\)", "g.pose().popPose()")
        swapRegex(pre1216, "\\bg\\.pose\\(\\)\\.translate\\(([^;]*)(?<!, 0)\\);", "g.pose().translate(\$1, 0);")
        swapRegex(pre1216, "\\bg\\.pose\\(\\)\\.scale\\(([^;]*)(?<!, 1)\\);", "g.pose().scale(\$1, 1);")

        // Before 1.21.5.
        val pre1215 = current.parsed < "1.21.5"
        swap(pre1215, "MobEffects.RESISTANCE", "MobEffects.DAMAGE_RESISTANCE")
        swap(pre1215, "getInventory().getSelectedItem()", "getInventory().getSelected()")

        // Before 1.21.2 (1.21 and 1.21.1).
        val pre1212 = current.parsed < "1.21.2"
        swap(pre1212, "weapon.getDamageSource(player)", "player.damageSources().playerAttack(player)")
        swap(pre1212, "net.minecraft.world.item.equipment.trim.", "net.minecraft.world.item.armortrim.")
        swap(pre1212, "EquipmentSlot.VALUES", "EquipmentSlot.values()")
        swapRegex(pre1212, "\\bItemUseAnimation\\b", "UseAnim")
        swap(pre1212, "lookupOrThrow(Registries.ENCHANTMENT)", "registryOrThrow(Registries.ENCHANTMENT)")
        swap(pre1212, "lookupOrThrow(Registries.DAMAGE_TYPE).get(key)", "registryOrThrow(Registries.DAMAGE_TYPE).getHolder(key)")
        swap(pre1212, "WorldPresets::createTestWorldDimensions", "WorldPresets::createNormalWorldDimensions")
    }
}
