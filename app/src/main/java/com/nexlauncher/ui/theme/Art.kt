package com.nexlauncher.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Poster art shipped inside the APK (`assets/art`).
 *
 * Every poster is a 16:9 image plus the accent colour that goes with it, so cards, the
 * background and the featured row always stay in the same palette.
 */
data class NexPoster(
    val id: String,
    val title: String,
    val tagline: String,
    val file: String,
    val accent: Color,
    val route: String
)

object NexArt {
    const val HERO_FILE = "hero-minecraft.jpg"

    val posters = listOf(
        NexPoster(
            "aurora", "Aurora Peaks", "Featured world",
            HERO_FILE, NexColors.NeonViolet, "versions"
        ),
        NexPoster(
            "pvp", "Duel Arena", "PvP kits",
            "poster-pvp.jpg", NexColors.NeonPink, "installer"
        ),
        NexPoster(
            "shaders", "Golden Hour", "Shader packs",
            "poster-shaders.jpg", NexColors.NeonAmber, "installer"
        ),
        NexPoster(
            "modpack", "Arcane Village", "Modpacks",
            "poster-modpack.jpg", NexColors.NeonCyan, "installer"
        ),
        NexPoster(
            "nether", "Nether Run", "Hardcore",
            "poster-nether.jpg", NexColors.NeonOrange, "versions"
        ),
        NexPoster(
            "cosmetics", "Wardrobe Drop", "Capes and skins",
            "poster-cosmetics.jpg", NexColors.NeonViolet, "wardrobe"
        ),
        NexPoster(
            "castle", "Stronghold", "Survival base",
            "poster-castle.jpg", NexColors.NeonTeal, "versions"
        )
    )

    val hero: NexPoster get() = posters.first()

    fun poster(id: String?): NexPoster = posters.firstOrNull { it.id == id } ?: hero

    /** Coil model for an asset image. */
    fun uri(file: String): String = "file:///android_asset/art/$file"

    /** Stable poster for an instance, so each card keeps the same art. */
    fun posterFor(seed: String): NexPoster {
        if (seed.isEmpty()) return hero
        val index = (seed.hashCode().toLong() and 0x7FFFFFFF) % posters.size
        return posters[index.toInt()]
    }
}
