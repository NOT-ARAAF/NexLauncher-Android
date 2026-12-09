package com.nexlauncher.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Local cosmetics catalogue.
 *
 * Every texture ships inside the APK (under `assets/cosmetics/`) and was generated for NexLauncher,
 * so there is no licence question and nothing is downloaded from a third party. Ownership is
 * stored on the device only: this is not an account-wide inventory and the UI says so.
 */
enum class CosmeticKind(val id: String, val label: String) {
    CAPE("cape", "Capes"),
    SKIN("skin", "Skins");

    companion object {
        fun fromId(id: String): CosmeticKind = entries.firstOrNull { it.id == id } ?: CAPE
    }
}

data class Cosmetic(
    val id: String,
    val name: String,
    val kind: CosmeticKind,
    val description: String,
    /** Path inside the APK assets, ready for Coil via `file:///android_asset/...`. */
    val assetPath: String,
    val palette: List<Long>
) {
    val assetUrl: String get() = "file:///android_asset/$assetPath"
    /** Cape textures are 64x32 and skin textures are 64x64, so previews need different ratios. */
    val aspect: Float get() = if (kind == CosmeticKind.CAPE) 2f else 1f
}

object CosmeticCatalogue {

    val items: List<Cosmetic> = listOf(
        Cosmetic(
            "cape-ember", "Ember Cape", CosmeticKind.CAPE,
            "Warm coal tones with ember chevrons.",
            "cosmetics/capes/cape-ember.png", listOf(0xFFC44428, 0xFFFFBA5C)
        ),
        Cosmetic(
            "cape-aurora", "Aurora Cape", CosmeticKind.CAPE,
            "Cold blue cloth with a mint aurora band.",
            "cosmetics/capes/cape-aurora.png", listOf(0xFF3478BE, 0xFF80FFD6)
        ),
        Cosmetic(
            "cape-void", "Void Cape", CosmeticKind.CAPE,
            "Deep purple weave for night builds.",
            "cosmetics/capes/cape-void.png", listOf(0xFF24223A, 0xFF9678FF)
        ),
        Cosmetic(
            "cape-emerald", "Emerald Cape", CosmeticKind.CAPE,
            "Trading-hall green with bright trim.",
            "cosmetics/capes/cape-emerald.png", listOf(0xFF187854, 0xFF96FFC8)
        ),
        Cosmetic(
            "cape-nether", "Nether Cape", CosmeticKind.CAPE,
            "Crimson cloth and a molten band.",
            "cosmetics/capes/cape-nether.png", listOf(0xFF782030, 0xFFFF8C50)
        ),
        Cosmetic(
            "skin-nex", "Nex Suit", CosmeticKind.SKIN,
            "The default NexLauncher explorer.",
            "cosmetics/skins/skin-nex.png", listOf(0xFF269A6C, 0xFF6CF0BE)
        ),
        Cosmetic(
            "skin-voyager", "Voyager", CosmeticKind.SKIN,
            "Blue field jacket with a brass visor.",
            "cosmetics/skins/skin-voyager.png", listOf(0xFF3A60A8, 0xFFFFD678)
        ),
        Cosmetic(
            "skin-ranger", "Ranger", CosmeticKind.SKIN,
            "Forest greens, built for long treks.",
            "cosmetics/skins/skin-ranger.png", listOf(0xFF567A3E, 0xFFE2ECB4)
        ),
        Cosmetic(
            "skin-drift", "Drift", CosmeticKind.SKIN,
            "Plum jacket with silver hair.",
            "cosmetics/skins/skin-drift.png", listOf(0xFFA64C6E, 0xFFFF96BE)
        )
    )

    fun byId(id: String): Cosmetic? = items.firstOrNull { it.id == id }

    fun of(kind: CosmeticKind): List<Cosmetic> = items.filter { it.kind == kind }

    fun search(query: String, kind: CosmeticKind? = null): List<Cosmetic> {
        val trimmed = query.trim()
        return items
            .filter { kind == null || it.kind == kind }
            .filter {
                trimmed.isEmpty() ||
                    it.name.contains(trimmed, ignoreCase = true) ||
                    it.description.contains(trimmed, ignoreCase = true)
            }
    }
}

/**
 * Device-local wardrobe state. Equipping never leaves the device; the in-game renderer would need
 * a matching server or mod, which is why the UI labels these items "local preview".
 */
class WardrobeStore(context: Context) {

    data class State(
        val owned: Set<String> = emptySet(),
        val equipped: Map<CosmeticKind, String> = emptyMap()
    ) {
        fun isOwned(id: String) = owned.contains(id)
        fun equippedIn(kind: CosmeticKind): Cosmetic? = equipped[kind]?.let { CosmeticCatalogue.byId(it) }
        /** Avatar source for the Home/profile card, using a real equipped skin or cape. */
        val avatarSkin: Cosmetic? get() = equippedIn(CosmeticKind.SKIN)
    }

    private val prefs = context.getSharedPreferences("nex_wardrobe", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<State> = _state

    fun current(): State = _state.value

    fun install(id: String): Result<Cosmetic> {
        val item = CosmeticCatalogue.byId(id)
            ?: return Result.failure(IllegalArgumentException("Unknown cosmetic '$id'"))
        if (item.kind == CosmeticKind.CAPE || item.kind == CosmeticKind.SKIN) {
            // The texture is bundled with the app; installing grants local ownership of it.
            commit(_state.value.copy(owned = _state.value.owned + id))
        }
        return Result.success(item)
    }

    fun equip(id: String): Result<State> {
        val item = CosmeticCatalogue.byId(id)
            ?: return Result.failure(IllegalArgumentException("Unknown cosmetic '$id'"))
        if (!_state.value.isOwned(id)) {
            return Result.failure(IllegalStateException("Install ${item.name} first — it is free."))
        }
        val next = _state.value.copy(equipped = _state.value.equipped + (item.kind to id))
        return Result.success(commit(next))
    }

    fun unequip(kind: CosmeticKind): State =
        commit(_state.value.copy(equipped = _state.value.equipped - kind))

    private fun commit(next: State): State {
        prefs.edit()
            .putStringSet(KEY_OWNED, next.owned)
            .apply {
                next.equipped.forEach { (kind, id) -> putString("eq_${kind.id}", id) }
                CosmeticKind.entries.filter { next.equipped[it] == null }
                    .forEach { remove("eq_${it.id}") }
            }
            .apply()
        _state.value = next
        return next
    }

    private fun load(): State {
        val owned = prefs.getStringSet(KEY_OWNED, emptySet())?.toSet().orEmpty()
        val equipped = CosmeticKind.entries.mapNotNull { kind ->
            prefs.getString("eq_${kind.id}", null)?.let { kind to it }
        }.toMap()
        return State(owned = owned, equipped = equipped)
    }

    private companion object {
        const val KEY_OWNED = "owned"
    }
}
