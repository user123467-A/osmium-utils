plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter active "26.3-fabric"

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
        swap(pre263, "InputConstants.isKeyDown(InputConstants.",
            "InputConstants.isKeyDown(net.minecraft.client.Minecraft.getInstance().getWindow(), InputConstants.")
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
        swap(pre262, "net.minecraft.advancements.predicates.", "net.minecraft.advancements.criterion.")
        swap(pre262, "weapon.getDamageSource(player)",
            "weapon.getDamageSource(player, () -> player.damageSources().playerAttack(player))")
        swap(pre262, "WorldPresets::createTestWorldDimensions", "WorldPresets::createFlatWorldDimensions")

        // Before 26.1 (1.21.x): the GUI drawing class was GuiGraphics, and "extract" methods were "render".
        val pre261 = current.parsed < "26.1"
        swap(pre261, "GuiGraphicsExtractor", "GuiGraphics")
        swapRegex(pre261, "\\b(g|graphics)\\.text\\(", "\$1.drawString(")
        swapRegex(pre261, "\\b(g|graphics)\\.centeredText\\(", "\$1.drawCenteredString(")
        swapRegex(pre261, "\\b(g|graphics)\\.outline\\(", "\$1.renderOutline(")
        swap(pre261, "void extractRenderState(", "void render(")
        swap(pre261, "super.extractRenderState(", "super.render(")
        swap(pre261, "void extractBackground(", "void renderBackground(")
        swap(pre261, "super.extractBackground(", "super.renderBackground(")
        swap(pre261, "\"extractSlot\"", "\"renderSlot\"")
        swap(pre261, "\"extractCrosshair\"", "\"renderCrosshair\"")
        swapRegex(pre261, "sendOverlayMessage\\((.*)\\);", "displayClientMessage(\$1, true);")
        swap(pre261, "\"handleContainerInput\"", "\"handleInventoryMouseClick\"")
        swap(pre261, "ContainerInput", "ClickType")

        // Before 1.21.11: Identifier was ResourceLocation.
        swapRegex(current.parsed < "1.21.11", "\\bIdentifier\\b", "ResourceLocation")
    }
}
