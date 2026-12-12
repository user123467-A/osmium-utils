plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter active "26.3-fabric"

stonecutter parameters {
    val (version, loader) = current.project.split('-', limit = 2)
    properties { tags(version, loader) }
    constants { match(loader, "fabric", "neoforge") }

    // The source is written for 26.3: these rewrite the built copy for other versions.
    replacements {
        // 26.4: screens read the mouse from the graphics object instead of getting it passed in.
        regex(current.parsed >= "26.4") {
            replace(
                "public void (extractRenderState|extractBackground)\\(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta\\) \\{" to
                    "public void \$1(GuiGraphicsExtractor g) { int mouseX = g.mouseX(), mouseY = g.mouseY(); float delta = g.partialTicks();",
                "public void (extractRenderState|extractBackground)\\(GuiGraphicsExtractor g\\) \\{ int mouseX = g\\.mouseX\\(\\), mouseY = g\\.mouseY\\(\\); float delta = g\\.partialTicks\\(\\);" to
                    "public void \$1(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {",
            )
        }
        regex(current.parsed >= "26.4") {
            replace(
                "super\\.(extractRenderState|extractBackground)\\(g, mouseX, mouseY, delta\\)" to "super.\$1(g)",
                "super\\.(extractRenderState|extractBackground)\\(g\\)" to "super.\$1(g, mouseX, mouseY, delta)",
            )
        }
        regex(current.parsed >= "26.4") {
            replace(
                "(\\w+)\\.visible = (true|false);" to "\$1.setVisible(\$2);",
                "(\\w+)\\.setVisible\\((true|false)\\);" to "\$1.visible = \$2;",
            )
        }
        string(current.parsed >= "26.4") {
            replace("button.visible &&", "button.isVisible() &&")
        }
        string(current.parsed >= "26.4") {
            replace("component.visit((style, whole)", "component.visitUnbounded((style, whole)")
        }
        // RenderPipeline sits in renderpearl only on 26.3.
        string(current.version != "26.3") {
            replace("com.mojang.renderpearl.api.pipeline", "com.mojang.blaze3d.pipeline")
        }
    }
}
