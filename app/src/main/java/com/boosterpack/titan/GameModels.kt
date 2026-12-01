package com.boosterpack.titan

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max

enum class Element(val title: String, val color: Int) {
    FIRE("Fire", 0xFFFF7548.toInt()), WATER("Water", 0xFF55C9FF.toInt()),
    NATURE("Nature", 0xFF72E69B.toInt()), THUNDER("Thunder", 0xFFFFE16B.toInt()),
    LIGHT("Light", 0xFFFFF1A8.toInt()), SHADOW("Shadow", 0xFFB58BFF.toInt());

    fun multiplierAgainst(target: Element): Float = when {
        this == FIRE && target == NATURE -> 1.5f
        this == FIRE && target == WATER -> .75f
        this == THUNDER && target == WATER -> 1.5f
        this == LIGHT && target == SHADOW -> 1.5f
        this == SHADOW && target == LIGHT -> 1.5f
        else -> 1f
    }
}

enum class RiftType(val title: String, val element: Element, val color: Int, val sky: Int, val ground: Int, val currencyName: String) {
    DEATH("Death Rift", Element.SHADOW, 0xFF9B75FF.toInt(), 0xFF211735.toInt(), 0xFF392044.toInt(), "Skulls"),
    EXOTIC("Exotic Rift", Element.THUNDER, 0xFFFFA66B.toInt(), 0xFF3A244A.toInt(), 0xFF63415A.toInt(), "Glitches"),
    LIFE("Life Rift", Element.LIGHT, 0xFF71E6B0.toInt(), 0xFF173B36.toInt(), 0xFF28634A.toInt(), "Vitality Orbs"),
    NATURE("Nature Rift", Element.NATURE, 0xFF8ACB65.toInt(), 0xFF193B2B.toInt(), 0xFF315C36.toInt(), "Apples")
}

enum class HeroRole(val title: String) { FIGHTER("Fighter"), ROGUE("Rogue"), SPELLCASTER("Spellcaster"), MAGE("Mage"), TANK("Tank"), ARCHER("Archer"), SUPPORT("Support"), ASSASSIN("Assassin") }

enum class PackType(val title: String, val cost: Long, val maxRarity: RarityTier, val color: Int, val unlockChapter: Int) {
    BASIC("Basic Pack", 1L, RarityTier.FULL_ART, 0xFFB8C1D1.toInt(), 1),
    ADVANCED("Advanced Pack", 2L, RarityTier.MYTHICAL, 0xFFC7D5E8.toInt(), 2),
    MAGIC("Magic Pack", 3L, RarityTier.ULTRA, 0xFFB879FF.toInt(), 3),
    ICON("Icon Pack", 3L, RarityTier.SECRET, 0xFFFFC85A.toInt(), 4);

    val boosterBoxCost: Long get() = 5L
    fun isUnlocked(chapter: Int): Boolean = chapter >= unlockChapter
}

enum class TomeType(val title: String, val baseCooldown: Float, val baseDamage: Float, val element: Element, val baseDurationSeconds: Float = 15f) {
    THUNDERSTORM("Thunderstorm", 7f, 42f, Element.THUNDER), FIRESTORM("Firestorm", 10f, 58f, Element.FIRE),
    FROST_NOVA("Frost Nova", 8f, 34f, Element.WATER), METEOR("Meteor Strike", 14f, 105f, Element.FIRE);

    fun upgradeCost(level: Int): Long = when (level) { 0 -> 125L; 1 -> 300L; 2 -> 600L; 3 -> 1000L; else -> 1500L + (level - 4L) * 750L }
}

/** Fifteen collectible tome tiers. A null roll means the tome remains unranked. */
enum class TomeRarity(
    val title: String,
    val denominator: Int,
    val color: Int,
    val damageMultiplier: Float,
    val radiusMultiplier: Float,
    val durationMultiplier: Float
) {
    MYTHIC("Mythic", 25, 0xFFB56BFF.toInt(), 1.00f, 1.00f, 1.00f),
    SECRET("Secret", 60, 0xFFFF6FCB.toInt(), 1.18f, 1.08f, 1.10f),
    ETHEREAL("Ethereal", 150, 0xFF73E7FF.toInt(), 1.36f, 1.16f, 1.20f),
    ETERNAL("Eternal", 400, 0xFFFFD36B.toInt(), 1.54f, 1.24f, 1.30f),
    MYTHIC_SECRET("Mythic Secret", 1000, 0xFFFF75A8.toInt(), 1.72f, 1.32f, 1.40f),
    MYTHIC_ETHEREAL("Mythic Ethereal", 2500, 0xFF72FFF0.toInt(), 1.90f, 1.40f, 1.50f),
    MYTHIC_ETERNAL("Mythic Eternal", 6000, 0xFFFFB85C.toInt(), 2.08f, 1.48f, 1.60f),
    COSMIC("Cosmic", 15000, 0xFF8E8BFF.toInt(), 2.26f, 1.56f, 1.70f),
    GODLY("Godly", 35000, 0xFFFFF29A.toInt(), 2.44f, 1.64f, 1.80f),
    ETHEREAL_ETERNAL("Ethereal Eternal", 80000, 0xFF8CFFD0.toInt(), 2.62f, 1.72f, 1.90f),
    ETHEREAL_COSMIC("Ethereal Cosmic", 200000, 0xFF8CCBFF.toInt(), 2.80f, 1.80f, 2.00f),
    GODLY_MYTHIC("Godly Mythic", 500000, 0xFFFF9C55.toInt(), 2.98f, 1.88f, 2.10f),
    SECRET_GODLY_ETHEREAL("Secret Godly Ethereal", 1250000, 0xFFFF83E8.toInt(), 3.16f, 1.96f, 2.20f),
    UNREAL("Unreal", 2500000, 0xFFFFFFFF.toInt(), 3.34f, 2.04f, 2.30f),
    TITANIC_ETHEREAL("Titanic Ethereal", 5000000, 0xFFFFD76A.toInt(), 3.52f, 2.12f, 2.40f);

    companion object {
        /** Each listed denominator is the exact base 1-in-N chance at 1x luck. */
        fun roll(totalLuck: Float, random: kotlin.random.Random): TomeRarity? {
            val luck = totalLuck.coerceAtLeast(0.01f).toDouble()
            val descending = values().reversed()
            val chances = descending.associateWith { (luck / it.denominator).coerceAtMost(1.0) }
            val rawTotal = chances.values.sum()
            val scale = if (rawTotal > 0.95) 0.95 / rawTotal else 1.0
            var remaining = 1.0
            descending.forEach { tier ->
                val chance = (chances[tier] ?: 0.0) * scale
                val conditional = if (remaining <= 0.0) 1.0 else (chance / remaining).coerceIn(0.0, 1.0)
                if (random.nextDouble() < conditional) return tier
                remaining -= chance
            }
            return null
        }

        fun fromName(value: String?): TomeRarity? = values().firstOrNull { it.name == value }
    }
}

enum class Biome(val title: String, val sky: Int, val ground: Int, val accent: Int, val enemy: String, val enemyElement: Element) {
    EMERALD_WOODS("Emerald Woods", 0xFF102C2A.toInt(), 0xFF24533D.toInt(), 0xFF72E6A0.toInt(), "Mossling", Element.NATURE),
    SCORCHED_CALDERA("Scorched Caldera", 0xFF381C20.toInt(), 0xFF63352C.toInt(), 0xFFFF9860.toInt(), "Cinderling", Element.FIRE),
    FROZEN_TUNDRA("Frozen Tundra", 0xFF172A43.toInt(), 0xFF31516A.toInt(), 0xFF9DEBFF.toInt(), "Frost Wisp", Element.WATER),
    VOID_ABYSS("Void Abyss", 0xFF1D1435.toInt(), 0xFF35204E.toInt(), 0xFFC38BFF.toInt(), "Voidling", Element.SHADOW),
    NEON_CITADEL("Neon Citadel", 0xFF101D3B.toInt(), 0xFF243B64.toInt(), 0xFF62F4FF.toInt(), "Sentinel", Element.THUNDER);
    companion object { fun forChapter(chapter: Int) = values()[(max(1, chapter) - 1) % values().size] }
}

enum class RarityTier(
    val title: String, val denominator: Int, val color: Int,
    val statMultiplier: Float, val gemReward: Int, val glowRadius: Float
) {
    COMMON("Common", 1, 0xFFB8C1D1.toInt(), 1f, 50, 0f),
    FOIL("Foil", 16, 0xFF62D9FF.toInt(), 1.12f, 65, 5f),
    FULL_ART("Full Art", 40, 0xFFB879FF.toInt(), 1.28f, 80, 8f),
    MYTHICAL("Mythical", 100, 0xFFFF6FCB.toInt(), 1.55f, 100, 12f),
    ULTRA("Ultra", 250, 0xFFFFC85A.toInt(), 1.9f, 120, 16f),
    SECRET("Secret", 600, 0xFF69FFB0.toInt(), 2.4f, 145, 20f);

    companion object {
        fun roll(luck: Float, random: kotlin.random.Random, maxRarity: RarityTier = SECRET): RarityTier {
            val multiplier = luck.coerceAtLeast(0.01f).toDouble()
            val rareTiers = values().filter { it != COMMON && it.ordinal <= maxRarity.ordinal }.reversed()
            val rawChances = rareTiers.associateWith { multiplier / it.denominator }
            val rawTotal = rawChances.values.sum()
            val scale = if (rawTotal > 0.95) 0.95 / rawTotal else 1.0
            var remainingProbability = 1.0
            rareTiers.forEach { tier ->
                val chance = (rawChances[tier] ?: 0.0) * scale
                val conditional = if (remainingProbability <= 0.0) 1.0 else (chance / remainingProbability).coerceIn(0.0, 1.0)
                if (random.nextDouble() < conditional) return tier
                remainingProbability -= chance
            }
            return COMMON
        }
        fun fromName(value: String?): RarityTier = when (value) {
            "EPIC" -> FULL_ART
            "INTRUDER", "TIME_TRAVELERS", "RIGGED" -> SECRET
            else -> values().firstOrNull { it.name == value } ?: COMMON
        }
    }
}

data class ShinyModifier(
    val attackMultiplier: Float = 1.5f,
    val hpMultiplier: Float = 1.5f,
    val sparkleColor: Int = 0xFFFFE88A.toInt()
) {
    companion object {
        const val DENOMINATOR = 100
        fun roll(random: kotlin.random.Random): Boolean = random.nextInt(DENOMINATOR) == 0
    }
}

enum class TomeSkillBranch { DURATION, AOE_RADIUS, DAMAGE }


data class HeroDefinition(
    val id: String, val name: String, val biome: Biome, val chapter: Int,
    val color: Int, val hp: Float, val damage: Float, val attackSpeed: Float = 1f,
    val range: Float = 180f, val luckAura: Float = 0f,
    val role: HeroRole = roleForHeroId(id), val element: Element = elementForBiome(biome),
    val packId: String = "", val foilBonus: String = ""
)

data class FoilStats(
    val hpMultiplier: Float = 1f, val damageMultiplier: Float = 1f,
    val attackSpeedMultiplier: Float = 1f, val rangeMultiplier: Float = 1f,
    val critChanceBonus: Float = 0f, val damageReductionBonus: Float = 0f
)

fun HeroDefinition.foilBonusDescription(): String = foilBonus.ifBlank { when (role) {
    HeroRole.FIGHTER, HeroRole.TANK -> "+10% DMG, +10% DEF"
    HeroRole.ROGUE, HeroRole.ASSASSIN -> "+15% Attack Speed, +10% Crit Chance"
    HeroRole.SPELLCASTER -> "+20% Spell Area DMG, +15% Spell Casting Speed"
    HeroRole.MAGE -> "+10% Magic DMG, +20% Damage Reduction"
    HeroRole.ARCHER -> "+15% Range, +10% Crit Chance"
    HeroRole.SUPPORT -> "+10% DMG, +20% Damage Reduction"
} }

private fun roleForHeroId(id: String): HeroRole {
    val key = id.lowercase()
    return when {
        listOf("archer", "sniper", "ranger").any { it in key } -> HeroRole.ARCHER
        listOf("witch", "mage", "sage", "oracle", "weaver", "scribe", "chronist").any { it in key } -> HeroRole.MAGE
        listOf("dancer", "stalker", "reaper", "ronin", "duelist", "phantom", "reaver").any { it in key } -> HeroRole.ROGUE
        listOf("guardian", "sentinel", "paladin", "vanguard", "colossus", "beast", "knight", "titan", "breaker").any { it in key } -> HeroRole.TANK
        listOf("bard", "druid", "mender", "queen", "seraph").any { it in key } -> HeroRole.SUPPORT
        listOf("sparkweaver", "alchemist", "sylph", "signal").any { it in key } -> HeroRole.SPELLCASTER
        else -> HeroRole.FIGHTER
    }
}

private fun elementForBiome(biome: Biome): Element = when (biome) {
    Biome.EMERALD_WOODS -> Element.NATURE
    Biome.SCORCHED_CALDERA -> Element.FIRE
    Biome.FROZEN_TUNDRA -> Element.WATER
    Biome.VOID_ABYSS -> Element.SHADOW
    Biome.NEON_CITADEL -> Element.THUNDER
}

fun HeroDefinition.foilStats(): FoilStats = when (role) {
    HeroRole.FIGHTER, HeroRole.TANK -> FoilStats(hpMultiplier = 1.10f, damageMultiplier = 1.10f, damageReductionBonus = .10f)
    HeroRole.ROGUE, HeroRole.ASSASSIN -> FoilStats(attackSpeedMultiplier = 1.15f, critChanceBonus = .10f)
    HeroRole.SPELLCASTER -> FoilStats(damageMultiplier = 1.20f, attackSpeedMultiplier = 1.15f)
    HeroRole.MAGE -> FoilStats(hpMultiplier = 1.20f, damageMultiplier = 1.10f, damageReductionBonus = .20f)
    HeroRole.ARCHER -> FoilStats(rangeMultiplier = 1.15f, critChanceBonus = .10f)
    HeroRole.SUPPORT -> FoilStats(hpMultiplier = 1.20f, damageMultiplier = 1.10f, damageReductionBonus = .20f)
}

object HeroCatalog {
    // Eight original heroes per biome/chapter: 40 collectible identities in total.
    val all: List<HeroDefinition> = listOf(
        HeroDefinition("volt_striker", "Volt Striker", Biome.EMERALD_WOODS, 1, 0xFF5CDFFF.toInt(), 105f, 23f),
        HeroDefinition("pyre_warden", "Pyre Warden", Biome.EMERALD_WOODS, 1, 0xFFFF875B.toInt(), 150f, 18f),
        HeroDefinition("frost_weaver", "Frost Weaver", Biome.EMERALD_WOODS, 1, 0xFF9DEBFF.toInt(), 100f, 21f),
        HeroDefinition("iron_vanguard", "Iron Vanguard", Biome.EMERALD_WOODS, 1, 0xFFC5B9A7.toInt(), 210f, 15f),
        HeroDefinition("shadow_stalker", "Shadow Stalker", Biome.EMERALD_WOODS, 1, 0xFFB58BFF.toInt(), 90f, 28f),
        HeroDefinition("chrono_sage", "Chrono Sage", Biome.EMERALD_WOODS, 1, 0xFFFFD36B.toInt(), 110f, 20f),
        HeroDefinition("titan_crusher", "Titan Crusher", Biome.EMERALD_WOODS, 1, 0xFFFF6F93.toInt(), 250f, 33f),
        HeroDefinition("bloom_guardian", "Bloom Guardian", Biome.EMERALD_WOODS, 1, 0xFF8BEB9C.toInt(), 175f, 19f),

        HeroDefinition("cinder_duelist", "Cinder Duelist", Biome.SCORCHED_CALDERA, 2, 0xFFFF7548.toInt(), 125f, 30f, 1.2f),
        HeroDefinition("magma_colossus", "Magma Colossus", Biome.SCORCHED_CALDERA, 2, 0xFFFF4F35.toInt(), 290f, 26f, .72f),
        HeroDefinition("ash_oracle", "Ash Oracle", Biome.SCORCHED_CALDERA, 2, 0xFFFFB16B.toInt(), 115f, 35f, .9f),
        HeroDefinition("flare_archer", "Flare Archer", Biome.SCORCHED_CALDERA, 2, 0xFFFFD15E.toInt(), 105f, 27f, 1.35f, 240f),
        HeroDefinition("ember_knight", "Ember Knight", Biome.SCORCHED_CALDERA, 2, 0xFFFF896B.toInt(), 205f, 22f),
        HeroDefinition("salamander_queen", "Salamander Queen", Biome.SCORCHED_CALDERA, 2, 0xFFFF5E79.toInt(), 155f, 32f),
        HeroDefinition("sunforge_monk", "Sunforge Monk", Biome.SCORCHED_CALDERA, 2, 0xFFFFD98A.toInt(), 180f, 24f),
        HeroDefinition("charred_revenant", "Charred Revenant", Biome.SCORCHED_CALDERA, 2, 0xFFB74C43.toInt(), 235f, 29f),

        HeroDefinition("glacier_lancer", "Glacier Lancer", Biome.FROZEN_TUNDRA, 3, 0xFF9CEBFF.toInt(), 150f, 34f, 1.05f, 220f),
        HeroDefinition("snowveil_mage", "Snowveil Mage", Biome.FROZEN_TUNDRA, 3, 0xFFC8F7FF.toInt(), 115f, 37f),
        HeroDefinition("aurora_sentinel", "Aurora Sentinel", Biome.FROZEN_TUNDRA, 3, 0xFF83D7E8.toInt(), 245f, 22f),
        HeroDefinition("permafrost_beast", "Permafrost Beast", Biome.FROZEN_TUNDRA, 3, 0xFF6CB4D5.toInt(), 310f, 31f, .7f),
        HeroDefinition("crystal_bard", "Crystal Bard", Biome.FROZEN_TUNDRA, 3, 0xFFD6F5FF.toInt(), 125f, 25f, 1.1f),
        HeroDefinition("blizzard_ronin", "Blizzard Ronin", Biome.FROZEN_TUNDRA, 3, 0xFFB6D8FF.toInt(), 135f, 42f, 1.25f),
        HeroDefinition("icebound_druid", "Icebound Druid", Biome.FROZEN_TUNDRA, 3, 0xFF8CC8B9.toInt(), 195f, 27f),
        HeroDefinition("polar_phantom", "Polar Phantom", Biome.FROZEN_TUNDRA, 3, 0xFFB8C9FF.toInt(), 105f, 39f, 1.3f),

        HeroDefinition("void_reaper", "Void Reaper", Biome.VOID_ABYSS, 4, 0xFF9C69E8.toInt(), 165f, 44f),
        HeroDefinition("rift_mender", "Rift Mender", Biome.VOID_ABYSS, 4, 0xFFCB91FF.toInt(), 145f, 30f),
        HeroDefinition("eclipse_knight", "Eclipse Knight", Biome.VOID_ABYSS, 4, 0xFF6E58B8.toInt(), 275f, 36f),
        HeroDefinition("starless_witch", "Starless Witch", Biome.VOID_ABYSS, 4, 0xFFD38BFF.toInt(), 120f, 48f, .85f, 260f),
        HeroDefinition("gravity_brawler", "Gravity Brawler", Biome.VOID_ABYSS, 4, 0xFF8D78B5.toInt(), 330f, 34f, .75f),
        HeroDefinition("nightmare_lion", "Nightmare Lion", Biome.VOID_ABYSS, 4, 0xFFB65B9B.toInt(), 255f, 41f),
        HeroDefinition("astral_scribe", "Astral Scribe", Biome.VOID_ABYSS, 4, 0xFFB6A0FF.toInt(), 130f, 40f),
        HeroDefinition("null_paladin", "Null Paladin", Biome.VOID_ABYSS, 4, 0xFF9C9BB8.toInt(), 300f, 33f),

        HeroDefinition("neon_ronin", "Neon Ronin", Biome.NEON_CITADEL, 5, 0xFF62F4FF.toInt(), 185f, 48f, 1.2f),
        HeroDefinition("circuit_queen", "Circuit Queen", Biome.NEON_CITADEL, 5, 0xFFFF67C9.toInt(), 155f, 51f),
        HeroDefinition("plasma_titan", "Plasma Titan", Biome.NEON_CITADEL, 5, 0xFF68A7FF.toInt(), 380f, 42f, .7f),
        HeroDefinition("holo_sniper", "Holo Sniper", Biome.NEON_CITADEL, 5, 0xFF9DFFEA.toInt(), 145f, 58f, .85f, 310f),
        HeroDefinition("quantum_guard", "Quantum Guard", Biome.NEON_CITADEL, 5, 0xFFB2B8FF.toInt(), 320f, 39f),
        HeroDefinition("fortune_weaver", "Fortune Weaver", Biome.NEON_CITADEL, 5, 0xFFFFD66E.toInt(), 165f, 31f, 1f, 190f, .18f),
        HeroDefinition("chaos_gambler", "Chaos Gambler", Biome.NEON_CITADEL, 5, 0xFFFF79A8.toInt(), 140f, 45f, 1.1f, 200f, .25f),
        HeroDefinition("overclock_archon", "Overclock Archon", Biome.NEON_CITADEL, 5, 0xFF8CFFF5.toInt(), 235f, 55f, .9f),
        // Four pack tiers. Each tier draws only from its own named hero pool.
        HeroDefinition("kael_vanguard", "Kael the Vanguard", Biome.EMERALD_WOODS, 1, 0xFF6FC7FF.toInt(), 220f, 26f, 1f, 170f, 0f, HeroRole.FIGHTER, Element.LIGHT, "basic", "+10% DMG, +10% DEF"),
        HeroDefinition("riven_swiftblade", "Riven Swiftblade", Biome.EMERALD_WOODS, 1, 0xFF70F0C0.toInt(), 105f, 34f, 1.45f, 205f, 0f, HeroRole.ROGUE, Element.THUNDER, "basic", "+15% Attack Speed, +10% Crit Chance"),
        HeroDefinition("lyra_sparkweaver", "Lyra Sparkweaver", Biome.EMERALD_WOODS, 1, 0xFFFFD56A.toInt(), 115f, 38f, .9f, 245f, 0f, HeroRole.SPELLCASTER, Element.THUNDER, "basic", "+20% Spell Area DMG, +15% Spell Casting Speed"),
        HeroDefinition("archon_vael", "Archon Vael", Biome.NEON_CITADEL, 5, 0xFFB98CFF.toInt(), 190f, 52f, 1f, 230f, 0f, HeroRole.MAGE, Element.LIGHT, "arcane", "+10% Magic DMG, +20% Damage Reduction"),
        HeroDefinition("silver_marshal", "Silver Marshal", Biome.FROZEN_TUNDRA, 3, 0xFFC7D5E8.toInt(), 260f, 30f, .9f, 180f, 0f, HeroRole.TANK, Element.WATER, "silver", "+12% DMG, +12% DEF"),
        HeroDefinition("pearl_dancer", "Pearl Dancer", Biome.FROZEN_TUNDRA, 3, 0xFF8DEBFF.toInt(), 125f, 36f, 1.3f, 210f, 0f, HeroRole.ROGUE, Element.WATER, "silver", "+15% Attack Speed, +10% Crit Chance"),
        HeroDefinition("gale_ranger", "Gale Ranger", Biome.EMERALD_WOODS, 1, 0xFF91E6A8.toInt(), 145f, 32f, 1.15f, 260f, 0f, HeroRole.ARCHER, Element.NATURE, "silver", "+15% Range, +10% Crit Chance"),
        HeroDefinition("moonlit_sentinel", "Moonlit Sentinel", Biome.VOID_ABYSS, 4, 0xFFD6C4FF.toInt(), 240f, 31f, .95f, 185f, 0f, HeroRole.SUPPORT, Element.LIGHT, "silver", "+10% DMG, +20% Damage Reduction"),
        HeroDefinition("ember_alchemist", "Ember Alchemist", Biome.SCORCHED_CALDERA, 2, 0xFFFF925C.toInt(), 130f, 43f, .95f, 240f, 0f, HeroRole.SPELLCASTER, Element.FIRE, "arcane", "+20% Spell Area DMG, +15% Spell Casting Speed"),
        HeroDefinition("stormcaller_nyx", "Stormcaller Nyx", Biome.NEON_CITADEL, 5, 0xFF7BEAFF.toInt(), 150f, 47f, 1.05f, 255f, 0f, HeroRole.MAGE, Element.THUNDER, "arcane", "+10% Magic DMG, +20% Damage Reduction"),
        HeroDefinition("verdant_oracle", "Verdant Oracle", Biome.EMERALD_WOODS, 1, 0xFF80E69B.toInt(), 165f, 39f, .9f, 230f, 0f, HeroRole.SUPPORT, Element.NATURE, "arcane", "+20% Spell Area DMG, +15% Spell Casting Speed"),
        HeroDefinition("rift_duelist", "Rift Duelist", Biome.VOID_ABYSS, 4, 0xFFB16EFF.toInt(), 155f, 50f, 1.25f, 190f, 0f, HeroRole.ASSASSIN, Element.SHADOW, "arcane", "+15% Attack Speed, +10% Crit Chance"),
        HeroDefinition("titan_breaker", "Titan Breaker", Biome.SCORCHED_CALDERA, 2, 0xFFFF7858.toInt(), 360f, 48f, .72f, 175f, 0f, HeroRole.FIGHTER, Element.FIRE, "titan", "+10% DMG, +10% DEF"),
        HeroDefinition("aegis_prime", "Aegis Prime", Biome.NEON_CITADEL, 5, 0xFF76DFFF.toInt(), 410f, 36f, .8f, 175f, 0f, HeroRole.TANK, Element.LIGHT, "titan", "+10% DMG, +20% Damage Reduction"),
        HeroDefinition("sunlance_aria", "Sunlance Aria", Biome.SCORCHED_CALDERA, 2, 0xFFFFD477.toInt(), 175f, 55f, 1.05f, 275f, 0f, HeroRole.ARCHER, Element.FIRE, "titan", "+15% Range, +10% Crit Chance"),
        HeroDefinition("dreadnought_korr", "Dreadnought Korr", Biome.VOID_ABYSS, 4, 0xFF8D7DBB.toInt(), 390f, 44f, .7f, 165f, 0f, HeroRole.TANK, Element.SHADOW, "titan", "+10% DMG, +20% Damage Reduction"),
        HeroDefinition("astral_sylph", "Astral Sylph", Biome.FROZEN_TUNDRA, 3, 0xFFB4F2FF.toInt(), 145f, 57f, 1.2f, 290f, 0f, HeroRole.SPELLCASTER, Element.WATER, "astral", "+20% Spell Area DMG, +15% Spell Casting Speed"),
        HeroDefinition("comet_archer", "Comet Archer", Biome.NEON_CITADEL, 5, 0xFFFFC96A.toInt(), 165f, 62f, 1.1f, 320f, 0f, HeroRole.ARCHER, Element.LIGHT, "astral", "+15% Range, +10% Crit Chance"),
        HeroDefinition("eon_chronist", "Eon Chronist", Biome.VOID_ABYSS, 4, 0xFF9BBDFF.toInt(), 190f, 54f, 1f, 255f, 0f, HeroRole.MAGE, Element.THUNDER, "astral", "+10% Magic DMG, +20% Damage Reduction"),
        HeroDefinition("nebula_guardian", "Nebula Guardian", Biome.FROZEN_TUNDRA, 3, 0xFF9CEBFF.toInt(), 340f, 45f, .85f, 190f, 0f, HeroRole.SUPPORT, Element.WATER, "astral", "+10% DMG, +20% Damage Reduction"),
        HeroDefinition("oblivion_empress", "Oblivion Empress", Biome.VOID_ABYSS, 4, 0xFFD17BFF.toInt(), 235f, 72f, 1f, 270f, 0f, HeroRole.MAGE, Element.SHADOW, "void", "+10% Magic DMG, +20% Damage Reduction"),
        HeroDefinition("paradox_reaver", "Paradox Reaver", Biome.NEON_CITADEL, 5, 0xFF7CF6E8.toInt(), 260f, 68f, 1.25f, 225f, 0f, HeroRole.ASSASSIN, Element.THUNDER, "void", "+15% Attack Speed, +10% Crit Chance"),
        HeroDefinition("seraph_zero", "Seraph Zero", Biome.VOID_ABYSS, 4, 0xFFFFF1A8.toInt(), 285f, 63f, 1f, 250f, 0f, HeroRole.SUPPORT, Element.LIGHT, "void", "+10% DMG, +20% Damage Reduction"),
        HeroDefinition("the_last_signal", "The Last Signal", Biome.NEON_CITADEL, 5, 0xFFFF6BCB.toInt(), 215f, 78f, 1.15f, 300f, 0f, HeroRole.SPELLCASTER, Element.SHADOW, "void", "+20% Spell Area DMG, +15% Spell Casting Speed"),
        HeroDefinition("death_skeleton", "Cursed Skeleton", Biome.VOID_ABYSS, 6, 0xFFB8B3C9.toInt(), 180f, 24f, 1f, 170f, 0f, HeroRole.FIGHTER, Element.SHADOW, "rift_death", "Skull upgrades increase HP and damage"),
        HeroDefinition("nature_trex", "T-Rex", Biome.EMERALD_WOODS, 6, 0xFF83C84D.toInt(), 520f, 54f, .55f, 160f, 0f, HeroRole.TANK, Element.NATURE, "rift_nature", "Roar: stuns all enemies for 15 seconds"),
        HeroDefinition("nature_amazon", "Amazon", Biome.EMERALD_WOODS, 6, 0xFFDA9A55.toInt(), 190f, 48f, .9f, 245f, 0f, HeroRole.ARCHER, Element.NATURE, "rift_nature", "Spear applies bleeding damage over time"),
        HeroDefinition("nature_ranger", "Ranger", Biome.EMERALD_WOODS, 6, 0xFF9FE36C.toInt(), 165f, 125f, .1f, 330f, 0f, HeroRole.ARCHER, Element.NATURE, "rift_nature", "Piercing arrow every 10 seconds"),
        HeroDefinition("dino_raider", "Dino Raider", Biome.EMERALD_WOODS, 6, 0xFFFFD16A.toInt(), 680f, 96f, .8f, 220f, 0f, HeroRole.FIGHTER, Element.NATURE, "rift_nature_fusion", "Fusion of T-Rex and Amazon")
    )
    fun byId(id: String) = all.firstOrNull { it.id == id }
    fun forChapter(chapter: Int) = all.filter { it.chapter == chapter }
    fun availableThrough(chapter: Int) = all.filter { it.chapter <= chapter.coerceAtLeast(1) }
    fun packHeroes(pack: PackType) = PackCatalog.heroes(pack)
}

object PackCatalog {
    val pools: Map<PackType, List<String>> = mapOf(
        PackType.BASIC to listOf("kael_vanguard", "riven_swiftblade", "lyra_sparkweaver"),
        PackType.ADVANCED to listOf(
            "cinder_duelist", "magma_colossus", "ash_oracle", "flare_archer", "ember_knight", "salamander_queen", "sunforge_monk", "charred_revenant",
            "silver_marshal", "pearl_dancer", "gale_ranger", "moonlit_sentinel"
        ),
        PackType.MAGIC to listOf("archon_vael", "ember_alchemist", "stormcaller_nyx", "verdant_oracle", "rift_duelist"),
        PackType.ICON to listOf("titan_breaker", "aegis_prime", "sunlance_aria", "dreadnought_korr", "astral_sylph", "comet_archer", "eon_chronist", "nebula_guardian", "oblivion_empress", "paradox_reaver", "seraph_zero", "the_last_signal")
    )
    fun heroes(pack: PackType): List<HeroDefinition> = pools[pack].orEmpty().mapNotNull(HeroCatalog::byId)
}


data class HeroSkill(val tier: Int, val killsRequired: Int, var unlocked: Boolean = false) {
    fun toJson() = JSONObject().put("tier", tier).put("killsRequired", killsRequired).put("unlocked", unlocked)
    companion object { fun fromJson(o: JSONObject) = HeroSkill(o.optInt("tier"), o.optInt("killsRequired"), o.optBoolean("unlocked")) }
}

data class Hero(
    val id: String, val name: String, val color: Int, var level: Int = 1, var kills: Int = 0,
    var copies: Int = 1, var skillTier: Int = 0, var maxHp: Float = 120f, var baseDamage: Float = 18f,
    var critDamage: Float = 1.5f, var attackSpeed: Float = 1f, var attackRange: Float = 180f,
    var bashChance: Float = 0.05f, var stunDuration: Float = 0.4f, var active: Boolean = true,
    var bestRarity: String = RarityTier.COMMON.name,
    val rarityCopies: MutableMap<String, Int> = mutableMapOf(),
    var element: Element = Element.NATURE, var role: HeroRole = HeroRole.FIGHTER, var foilBonus: String = "+10% DMG, +10% DEF", var shinyCopies: Int = 0
) {
    val nextMilestone: Int get() = listOf(3, 15, 50, 150, 500).getOrNull(skillTier) ?: Int.MAX_VALUE
    fun registerKill() {
        kills++
        while (skillTier < 5 && kills >= listOf(3, 15, 50, 150, 500)[skillTier]) {
            skillTier++; maxHp *= 1.08f; baseDamage *= 1.12f; critDamage += .12f
            attackSpeed *= 1.06f; attackRange += 12f; bashChance = (bashChance + .015f).coerceAtMost(.35f); stunDuration += .08f
        }
    }
    fun toJson() = JSONObject().put("id", id).put("name", name).put("color", color).put("level", level)
        .put("kills", kills).put("copies", copies).put("skillTier", skillTier).put("maxHp", maxHp.toDouble())
        .put("baseDamage", baseDamage.toDouble()).put("critDamage", critDamage.toDouble())
        .put("attackSpeed", attackSpeed.toDouble()).put("attackRange", attackRange.toDouble())
        .put("bashChance", bashChance.toDouble()).put("stunDuration", stunDuration.toDouble())
        .put("active", active).put("bestRarity", bestRarity).put("shinyCopies", shinyCopies).put("element", element.name).put("role", role.name).put("foilBonus", foilBonus).put("rarityCopies", JSONObject().also { o -> rarityCopies.forEach { (k, v) -> o.put(k, v) } })
    companion object {
        fun fromDefinition(d: HeroDefinition) = Hero(d.id, d.name, d.color, copies = 0, maxHp = d.hp, baseDamage = d.damage,
            attackSpeed = d.attackSpeed, attackRange = d.range, active = false, element = d.element, role = d.role, foilBonus = d.foilBonusDescription())
        fun create(id: String, name: String, color: Int, hp: Float, dmg: Float) = Hero(id, name, color, maxHp = hp, baseDamage = dmg)
        fun fromJson(o: JSONObject) = Hero(o.optString("id"), o.optString("name"), o.optInt("color", 0xFF8D75FF.toInt()),
            o.optInt("level", 1), o.optInt("kills", 0), o.optInt("copies", 1), o.optInt("skillTier", 0),
            o.optDouble("maxHp", 120.0).toFloat(), o.optDouble("baseDamage", 18.0).toFloat(),
            o.optDouble("critDamage", 1.5).toFloat(), o.optDouble("attackSpeed", 1.0).toFloat(),
            o.optDouble("attackRange", 180.0).toFloat(), o.optDouble("bashChance", .05).toFloat(),
            o.optDouble("stunDuration", .4).toFloat(), o.optBoolean("active", true), o.optString("bestRarity", "COMMON"),
            mutableMapOf<String, Int>().also { map ->
                val savedCopies = o.optJSONObject("rarityCopies")
                if (savedCopies != null) {
                    val keys = savedCopies.keys()
                    while (keys.hasNext()) { val key = keys.next(); map[key] = savedCopies.optInt(key) }
                } else if (o.optInt("copies", 1) > 0) map[o.optString("bestRarity", "COMMON")] = o.optInt("copies", 1)
            }, Element.values().firstOrNull { it.name == o.optString("element") } ?: Element.NATURE, HeroRole.values().firstOrNull { it.name == o.optString("role") } ?: HeroRole.FIGHTER, o.optString("foilBonus", "+10% DMG, +10% DEF"), o.optInt("shinyCopies", 0).coerceAtLeast(0))
    }
}

data class TomeQuest(val tome: String, var triggers: Int = 0, var claimed: Boolean = false, var durationLevel: Int = 0, var radiusLevel: Int = 0, var damageLevel: Int = 0) {
    val goal: Int get() = when (tome) { TomeType.THUNDERSTORM.name -> 25; TomeType.FIRESTORM.name -> 35; TomeType.FROST_NOVA.name -> 30; else -> 20 }
    fun toJson() = JSONObject().put("tome", tome).put("triggers", triggers).put("claimed", claimed).put("durationLevel", durationLevel).put("radiusLevel", radiusLevel).put("damageLevel", damageLevel)
    companion object { fun fromJson(o: JSONObject) = TomeQuest(o.optString("tome"), o.optInt("triggers"), o.optBoolean("claimed"), o.optInt("durationLevel"), o.optInt("radiusLevel"), o.optInt("damageLevel")) }
}

data class Accessory(val id: String, val name: String, val attackBonus: Float, val critBonus: Float,
                    val cooldownReduction: Float, var equipped: Boolean = false) {
    fun toJson() = JSONObject().put("id", id).put("name", name).put("attackBonus", attackBonus.toDouble())
        .put("critBonus", critBonus.toDouble()).put("cooldownReduction", cooldownReduction.toDouble()).put("equipped", equipped)
    companion object { fun fromJson(o: JSONObject) = Accessory(o.optString("id"), o.optString("name"), o.optDouble("attackBonus").toFloat(), o.optDouble("critBonus").toFloat(), o.optDouble("cooldownReduction").toFloat(), o.optBoolean("equipped")) }
}

data class LuckArtifact(val id: String, val name: String, val luckPercent: Float, val description: String, var equipped: Boolean = true) {
    fun toJson() = JSONObject().put("id", id).put("name", name).put("luckPercent", luckPercent.toDouble()).put("description", description).put("equipped", equipped)
    companion object { fun fromJson(o: JSONObject) = LuckArtifact(o.optString("id"), o.optString("name"), o.optDouble("luckPercent").toFloat(), o.optString("description"), o.optBoolean("equipped", true)) }
}

data class CursorUpgrade(var damageLevel: Int = 0, var radiusLevel: Int = 0, var autoSlashLevel: Int = 0, var packSpeedLevel: Int = 0) {
    val damage: Float get() = 18f * (1f + damageLevel * .65f)
    val radius: Float get() = 52f + radiusLevel * 18f
    val autoSlashInterval: Float get() = (1.25f / (1f + autoSlashLevel * .28f)).coerceAtLeast(.18f)
    val packSpeed: Float get() = 1f + packSpeedLevel * .18f
    fun toJson() = JSONObject().put("damageLevel", damageLevel).put("radiusLevel", radiusLevel).put("autoSlashLevel", autoSlashLevel).put("packSpeedLevel", packSpeedLevel)
    companion object { fun fromJson(o: JSONObject) = CursorUpgrade(o.optInt("damageLevel"), o.optInt("radiusLevel"), o.optInt("autoSlashLevel"), o.optInt("packSpeedLevel")) }
}

data class Quest(val id: String, val title: String, val goal: Int, val coinMultiplierReward: Float, var progress: Int = 0, var claimed: Boolean = false) {
    fun toJson() = JSONObject().put("id", id).put("title", title).put("goal", goal).put("coinMultiplierReward", coinMultiplierReward.toDouble()).put("progress", progress).put("claimed", claimed)
    companion object { fun fromJson(o: JSONObject) = Quest(o.optString("id"), o.optString("title"), o.optInt("goal"), o.optDouble("coinMultiplierReward", .1).toFloat(), o.optInt("progress"), o.optBoolean("claimed")) }
}

data class GameState(
    var coins: Long = 3, var coinCap: Long = 3, var nextRunTemporaryCoins: Long = 0, var activeRunTemporaryCoins: Long = 0, var deathCoinsThisRun: Long = 0, var act2DeathCoinSkill: Boolean = false, var act2DeathCoinSkillTier: Int = 0, var rainbowGems: Int = 8, var titanCores: Int = 0,
    var chapter: Int = 1, var wave: Int = 1, var totalKills: Int = 0,
    var act1LichKingDefeated: Boolean = false,
    var act2Chapter: Int = 1, var act2Entered: Boolean = false,
    val clearedRifts: MutableSet<String> = mutableSetOf(),
    var apples: Long = 0, var skulls: Long = 0, var glitches: Long = 0, var vitalityOrbs: Long = 0,
    var skeletonUpgradeLevel: Int = 0,
    var natureTrexSkillTier: Int = 0, var natureAmazonSkillTier: Int = 0,
    var dinoRaiderUnlocked: Boolean = false,
    var towerHpUpgradeOptions: Int = 0, var pendingTowerHpUpgrade: Boolean = false,
    var cursedCursorActive: Boolean = false,
    var towerHp: Float = 1200f, var towerMaxHp: Float = 1200f, var towerLevel: Int = 1,
    var luck: Float = 1f, var globalHeroBonus: Float = 0f, var biomeLuckLevel: Int = 0,
    var startingPacksLevel: Int = 0, var coinMultiplier: Float = 1f, var runEnded: Boolean = false,
    var packsOpened: Int = 0, var rerolls: Int = 0, var freePacks: Int = 0, var boosterBoxes: Int = 0, var selectedPack: String = PackType.BASIC.name,
    val freePackInventory: MutableMap<String, Int> = mutableMapOf(),
    var packGeneratorLevel: Int = 0, var packGeneratorProgress: Float = 0f,
    val heroes: MutableList<Hero> = HeroCatalog.all.map { Hero.fromDefinition(it).apply {
        val starter = id in setOf("volt_striker", "pyre_warden", "frost_weaver", "iron_vanguard", "shadow_stalker", "chrono_sage")
        copies = if (starter) 1 else 0
        if (starter) rarityCopies[RarityTier.COMMON.name] = 1
        active = starter
    } }.toMutableList(),
    val unlockedTomes: MutableSet<String> = mutableSetOf(TomeType.THUNDERSTORM.name),
    val equippedTomes: MutableSet<String> = mutableSetOf(TomeType.THUNDERSTORM.name),
    val tomeQuests: MutableList<TomeQuest> = TomeType.values().map { TomeQuest(it.name) }.toMutableList(),
    val tomeRarities: MutableMap<String, String> = mutableMapOf(TomeType.THUNDERSTORM.name to "STANDARD"),
    val accessories: MutableList<Accessory> = mutableListOf(),
    val artifacts: MutableList<LuckArtifact> = mutableListOf(),
    val cursorUpgrade: CursorUpgrade = CursorUpgrade(),
    val quests: MutableList<Quest> = mutableListOf(
        Quest("slay_50", "Defeat 50 enemies", 50, .15f), Quest("open_20", "Open 20 booster packs", 20, .10f),
        Quest("reach_3", "Reach Chapter 3", 3, .20f), Quest("boss_3", "Defeat 3 chapter bosses", 3, .25f)
    ),
    val collectionClaimed: MutableSet<Int> = mutableSetOf(),
    val collection: MutableMap<String, Int> = mutableMapOf(),
    val collectionRewardsClaimed: MutableSet<String> = mutableSetOf()
) {
    val effectiveCoinCap: Long get() = coinCap + activeRunTemporaryCoins
    val packGeneratorInterval: Float get() = (20f - packGeneratorLevel * 3f).coerceAtLeast(5f)
    fun addCoins(amount: Long) { coins = (coins + amount.coerceAtLeast(0L)).coerceAtMost(effectiveCoinCap) }
    fun addFreePack(pack: PackType, amount: Int = 1) { freePackInventory[pack.name] = (freePackInventory[pack.name] ?: 0) + amount.coerceAtLeast(0) }
    fun availableFreePacks(pack: PackType): Int = freePacks + (freePackInventory[pack.name] ?: 0)
    fun consumeFreePack(pack: PackType): Boolean {
        val typed = freePackInventory[pack.name] ?: 0
        if (typed > 0) { freePackInventory[pack.name] = typed - 1; return true }
        if (freePacks > 0) { freePacks--; return true }
        return false
    }
    fun unlocks(pack: PackType): Boolean = pack.isUnlocked(chapter)
    fun isRiftCleared(rift: RiftType): Boolean = rift.name in clearedRifts
    fun clearRift(rift: RiftType): Boolean {
        val newlyCleared = clearedRifts.add(rift.name)
        if (newlyCleared) {
            val exclusiveHeroes = HeroCatalog.all.filter { it.packId == "rift_${rift.name.lowercase()}" }
            exclusiveHeroes.forEach { definition ->
                val owned = heroes.firstOrNull { it.id == definition.id } ?: Hero.fromDefinition(definition).also { heroes.add(it) }
                if (owned.copies <= 0) {
                    owned.copies = 1
                    owned.rarityCopies[RarityTier.COMMON.name] = 1
                    owned.active = true
                }
            }
            when (rift) {
                RiftType.NATURE -> act2Chapter = max(act2Chapter, 1)
                RiftType.DEATH -> act2Chapter = max(act2Chapter, 2)
                RiftType.EXOTIC -> act2Chapter = max(act2Chapter, 3)
                RiftType.LIFE -> act2Chapter = max(act2Chapter, 4)
            }
        }
        return newlyCleared
    }
    fun canEnterAct2Chapter(act2Chapter: Int): Boolean = when (act2Chapter) {
        1 -> isRiftCleared(RiftType.NATURE)
        2 -> isRiftCleared(RiftType.DEATH)
        3 -> isRiftCleared(RiftType.EXOTIC)
        4 -> isRiftCleared(RiftType.LIFE)
        else -> false
    }
    fun isAct2HardGateActive(): Boolean = act1LichKingDefeated && act2Entered && !isRiftCleared(RiftType.NATURE)
    fun enterAct2(): Boolean {
        if (!act1LichKingDefeated) return false
        act2Entered = true
        chapter = 5
        act2Chapter = 1
        wave = 1
        runEnded = false
        return true
    }
    fun enterAct2Chapter(targetChapter: Int): Boolean {
        if (!act1LichKingDefeated || targetChapter !in 1..4 || !canEnterAct2Chapter(targetChapter)) return false
        act2Entered = true
        act2Chapter = targetChapter
        chapter = 4 + targetChapter
        wave = 1
        runEnded = false
        return true
    }
    fun riftCurrency(rift: RiftType): Long = when (rift) {
        RiftType.NATURE -> apples
        RiftType.DEATH -> skulls
        RiftType.EXOTIC -> glitches
        RiftType.LIFE -> vitalityOrbs
    }
    fun spendRiftCurrency(rift: RiftType, amount: Long): Boolean {
        if (amount < 0L || riftCurrency(rift) < amount) return false
        when (rift) {
            RiftType.NATURE -> apples -= amount
            RiftType.DEATH -> skulls -= amount
            RiftType.EXOTIC -> glitches -= amount
            RiftType.LIFE -> vitalityOrbs -= amount
        }
        return true
    }
    fun registerPackOpened(): Boolean {
        packsOpened++
        if (packsOpened > 0 && packsOpened % 5 == 0) cursedCursorActive = true
        return cursedCursorActive
    }
    fun resolveCursedPack(sacrificedHeroes: Int): Int {
        if (!cursedCursorActive) return 0
        val sacrificed = sacrificedHeroes.coerceAtLeast(0)
        skulls += sacrificed.toLong()
        cursedCursorActive = false
        return sacrificed
    }
    fun addRiftCurrency(rift: RiftType, amount: Long = 1L) {
        val safe = amount.coerceAtLeast(0L)
        when (rift) { RiftType.NATURE -> apples += safe; RiftType.DEATH -> skulls += safe; RiftType.EXOTIC -> glitches += safe; RiftType.LIFE -> vitalityOrbs += safe }
    }
    fun enterNewAreaOrRift() {
        towerHpUpgradeOptions++
        pendingTowerHpUpgrade = true
    }
    fun purchaseTowerHpUpgrade(): Boolean {
        if (towerHpUpgradeOptions <= 0 && !pendingTowerHpUpgrade) return false
        towerMaxHp *= 2f
        towerHp = (towerHp * 2f).coerceAtMost(towerMaxHp)
        if (towerHpUpgradeOptions > 0) towerHpUpgradeOptions--
        pendingTowerHpUpgrade = towerHpUpgradeOptions > 0
        return true
    }
    fun upgradeNatureSkill(heroId: String): Boolean {
        val currentTier = when (heroId) {
            "nature_trex" -> natureTrexSkillTier
            "nature_amazon" -> natureAmazonSkillTier
            else -> return false
        }
        val cost = 10L * (currentTier + 1)
        if (!spendRiftCurrency(RiftType.NATURE, cost)) return false
        when (heroId) { "nature_trex" -> natureTrexSkillTier++; "nature_amazon" -> natureAmazonSkillTier++ }
        if (natureTrexSkillTier > 0 && natureAmazonSkillTier > 0) dinoRaiderUnlocked = true
        if (dinoRaiderUnlocked) heroes.firstOrNull { it.id == "dino_raider" }?.let { if (it.copies <= 0) { it.copies = 1; it.rarityCopies[RarityTier.COMMON.name] = 1 }; it.active = true }
        return true
    }
    fun activeHeroLimit(rift: RiftType?): Int = if (rift == RiftType.NATURE) 5 else Int.MAX_VALUE
    fun canDeployMore(rift: RiftType?, deployedCount: Int): Boolean = deployedCount < activeHeroLimit(rift)
    fun upgradeSkeleton(): Boolean {
        val cost = 10L * (skeletonUpgradeLevel + 1)
        if (skulls < cost) return false
        skulls -= cost
        skeletonUpgradeLevel++
        heroes.filter { it.id == "death_skeleton" }.forEach { skeleton ->
            skeleton.maxHp *= 1.15f
            skeleton.baseDamage *= 1.20f
            skeleton.skillTier = skeletonUpgradeLevel
        }
        return true
    }
    fun packPool(pack: PackType): List<HeroDefinition> {
        val base = PackCatalog.heroes(pack).toMutableList()
        RiftType.values().filter { isRiftCleared(it) }.forEach { rift ->
            base.addAll(HeroCatalog.all.filter { it.packId == "rift_${rift.name.lowercase()}" })
        }
        if (dinoRaiderUnlocked) HeroCatalog.byId("dino_raider")?.let { base.add(it) }
        return base.distinctBy { it.id }.ifEmpty { PackCatalog.heroes(pack) }
    }
    fun tomeSkillCap(): Int = PackType.values().filter { it.isUnlocked(chapter) }.maxOfOrNull { it.ordinal + 1 } ?: 1
    fun biome() = Biome.forChapter(chapter)
    fun activeHeroes() = heroes.filter { it.active }
    fun equippedAccessories() = accessories.filter { it.equipped }
    fun accessoryAttack() = equippedAccessories().sumOf { it.attackBonus.toDouble() }.toFloat()
    fun accessoryCrit() = equippedAccessories().sumOf { it.critBonus.toDouble() }.toFloat()
    fun accessoryCdr() = equippedAccessories().sumOf { it.cooldownReduction.toDouble() }.toFloat()
    fun artifactLuck() = artifacts.filter { it.equipped }.sumOf { it.luckPercent.toDouble() }.toFloat()
    fun deployedHeroLuck() = activeHeroes().sumOf { ((HeroCatalog.byId(it.id)?.luckAura ?: 0f) * it.copies.coerceAtLeast(1)).toDouble() }.toFloat()
    fun totalLuck() = (luck + artifactLuck() + deployedHeroLuck() + biomeLuckLevel * .12f).coerceAtLeast(.01f)
    fun tomeRarity(tome: String): TomeRarity? = TomeRarity.fromName(tomeRarities[tome])
    fun collectionKey(heroId: String, rarity: RarityTier) = "$heroId|${rarity.name}"
    fun hasDiscovered(heroId: String, rarity: RarityTier) = (collection[collectionKey(heroId, rarity)] ?: 0) > 0

    fun toJson(): JSONObject {
        fun array(items: Iterable<JSONObject>) = JSONArray().also { a -> items.forEach { a.put(it) } }
        val collectionJson = JSONObject(); collection.forEach { (k, v) -> collectionJson.put(k, v) }
        return JSONObject().put("version", 6).put("coins", coins).put("coinCap", coinCap).put("nextRunTemporaryCoins", nextRunTemporaryCoins).put("activeRunTemporaryCoins", activeRunTemporaryCoins).put("deathCoinsThisRun", deathCoinsThisRun).put("act2DeathCoinSkill", act2DeathCoinSkill).put("act2DeathCoinSkillTier", act2DeathCoinSkillTier).put("rainbowGems", rainbowGems).put("titanCores", titanCores)
            .put("chapter", chapter).put("currentChapter", chapter).put("wave", wave).put("totalKills", totalKills)
            .put("act1LichKingDefeated", act1LichKingDefeated).put("act2Chapter", act2Chapter).put("act2Entered", act2Entered).put("clearedRifts", JSONArray(clearedRifts.toList()))
            .put("riftCurrencies", JSONObject().put("apples", apples).put("skulls", skulls).put("glitches", glitches).put("vitalityOrbs", vitalityOrbs))
            .put("skeletonUpgradeLevel", skeletonUpgradeLevel).put("natureTrexSkillTier", natureTrexSkillTier).put("natureAmazonSkillTier", natureAmazonSkillTier)
            .put("dinoRaiderUnlocked", dinoRaiderUnlocked).put("towerHpUpgradeOptions", towerHpUpgradeOptions).put("pendingTowerHpUpgrade", pendingTowerHpUpgrade)
            .put("cursedCursorActive", cursedCursorActive).put("towerHp", towerHp.toDouble())
            .put("towerMaxHp", towerMaxHp.toDouble()).put("towerLevel", towerLevel).put("luck", luck.toDouble())
            .put("globalHeroBonus", globalHeroBonus.toDouble()).put("biomeLuckLevel", biomeLuckLevel)
            .put("startingPacksLevel", startingPacksLevel).put("coinMultiplier", coinMultiplier.toDouble())
            .put("runEnded", runEnded).put("packsOpened", packsOpened).put("rerolls", rerolls).put("freePacks", freePacks).put("boosterBoxes", boosterBoxes).put("selectedPack", selectedPack).put("freePackInventory", JSONObject().also { out -> freePackInventory.forEach { (key, value) -> out.put(key, value) } }).put("packGeneratorLevel", packGeneratorLevel).put("packGeneratorProgress", packGeneratorProgress.toDouble())
            .put("heroes", array(heroes.map { it.toJson() })).put("unlockedTomes", JSONArray(unlockedTomes.toList()))
            .put("equippedTomes", JSONArray(equippedTomes.toList())).put("tomeQuests", array(tomeQuests.map { it.toJson() }))
            .put("tomeRarities", JSONObject().also { out -> tomeRarities.forEach { (key, value) -> out.put(key, value) } })
            .put("accessories", array(accessories.map { it.toJson() })).put("artifacts", array(artifacts.map { it.toJson() }))
            .put("cursorUpgrade", cursorUpgrade.toJson()).put("quests", array(quests.map { it.toJson() }))
            .put("milestoneClaimed", JSONArray(collectionClaimed.toList())).put("collectionClaimed", JSONArray(collectionRewardsClaimed.toList())).put("collection", collectionJson)
            .put("collectionRewardsClaimed", JSONArray(collectionRewardsClaimed.toList()))
            .put("unlockedHeroes", JSONArray(heroes.filter { it.copies > 0 }.map { it.id }))
            .put("heroLevels", JSONObject().also { out -> heroes.forEach { out.put(it.id, it.level) } })
            .put("heroKillCounts", JSONObject().also { out -> heroes.forEach { out.put(it.id, it.kills) } })
            .put("tomeLevels", JSONObject().also { out -> tomeQuests.forEach { out.put(it.tome, it.durationLevel) } })
            .put("skillTreeLevels", cursorUpgrade.toJson())
            .put("questProgress", JSONObject().also { out -> quests.forEach { out.put(it.id, it.progress) } })
    }

    companion object {
        fun fromJson(o: JSONObject): GameState {
            val s = GameState(
                coins = max(0L, o.optLong("coins", 3)), coinCap = max(3L, o.optLong("coinCap", 3)), nextRunTemporaryCoins = max(0L, o.optLong("nextRunTemporaryCoins", 0)), activeRunTemporaryCoins = max(0L, o.optLong("activeRunTemporaryCoins", 0)), deathCoinsThisRun = max(0L, o.optLong("deathCoinsThisRun", 0)), act2DeathCoinSkill = o.optBoolean("act2DeathCoinSkill", false), act2DeathCoinSkillTier = o.optInt("act2DeathCoinSkillTier", if (o.optBoolean("act2DeathCoinSkill", false)) 3 else 0).coerceIn(0, 3), rainbowGems = max(0, o.optInt("rainbowGems", 8)), titanCores = max(0, o.optInt("titanCores", 0)),
                chapter = max(1, o.optInt("currentChapter", o.optInt("chapter", 1))), wave = max(1, o.optInt("wave", 1)), totalKills = max(0, o.optInt("totalKills", 0)),
                towerHp = o.optDouble("towerHp", 1200.0).toFloat(), towerMaxHp = o.optDouble("towerMaxHp", 1200.0).toFloat(),
                towerLevel = max(1, o.optInt("towerLevel", 1)), luck = o.optDouble("luck", 1.0).toFloat(),
                globalHeroBonus = o.optDouble("globalHeroBonus", 0.0).toFloat(), biomeLuckLevel = o.optInt("biomeLuckLevel", 0),
                startingPacksLevel = o.optInt("startingPacksLevel", 0), coinMultiplier = o.optDouble("coinMultiplier", 1.0).toFloat(),
                runEnded = o.optBoolean("runEnded", false), packsOpened = o.optInt("packsOpened", 0), rerolls = o.optInt("rerolls", 0), freePacks = max(0, o.optInt("freePacks", 0)), boosterBoxes = max(0, o.optInt("boosterBoxes", 0)), selectedPack = o.optString("selectedPack", PackType.BASIC.name), packGeneratorLevel = o.optInt("packGeneratorLevel", 0).coerceIn(0, 5), packGeneratorProgress = o.optDouble("packGeneratorProgress", 0.0).toFloat().coerceAtLeast(0f)
            )
            s.act1LichKingDefeated = o.optBoolean("act1LichKingDefeated", s.chapter >= 4)
            s.act2Chapter = o.optInt("act2Chapter", 1).coerceIn(1, 4)
            s.act2Entered = o.optBoolean("act2Entered", s.chapter >= 5)
            o.optJSONArray("clearedRifts")?.let { a -> for (i in 0 until a.length()) RiftType.values().firstOrNull { it.name == a.optString(i) }?.let { s.clearedRifts.add(it.name) } }
            s.clearedRifts.forEach { name -> RiftType.values().firstOrNull { it.name == name }?.let { rift ->
                when (rift) {
                    RiftType.NATURE -> s.act2Chapter = max(s.act2Chapter, 1)
                    RiftType.DEATH -> s.act2Chapter = max(s.act2Chapter, 2)
                    RiftType.EXOTIC -> s.act2Chapter = max(s.act2Chapter, 3)
                    RiftType.LIFE -> s.act2Chapter = max(s.act2Chapter, 4)
                }
            } }
            o.optJSONObject("riftCurrencies")?.let { c -> s.apples = c.optLong("apples", 0).coerceAtLeast(0); s.skulls = c.optLong("skulls", 0).coerceAtLeast(0); s.glitches = c.optLong("glitches", 0).coerceAtLeast(0); s.vitalityOrbs = c.optLong("vitalityOrbs", 0).coerceAtLeast(0) }
            s.skeletonUpgradeLevel = o.optInt("skeletonUpgradeLevel", 0).coerceAtLeast(0)
            s.natureTrexSkillTier = o.optInt("natureTrexSkillTier", 0).coerceAtLeast(0)
            s.natureAmazonSkillTier = o.optInt("natureAmazonSkillTier", 0).coerceAtLeast(0)
            s.dinoRaiderUnlocked = o.optBoolean("dinoRaiderUnlocked", s.natureTrexSkillTier > 0 && s.natureAmazonSkillTier > 0)
            s.towerHpUpgradeOptions = o.optInt("towerHpUpgradeOptions", 0).coerceAtLeast(0)
            s.pendingTowerHpUpgrade = o.optBoolean("pendingTowerHpUpgrade", false)
            if (s.pendingTowerHpUpgrade && s.towerHpUpgradeOptions == 0) s.towerHpUpgradeOptions = 1
            s.cursedCursorActive = o.optBoolean("cursedCursorActive", false)
            s.coins = s.coins.coerceAtMost(s.effectiveCoinCap)
            s.act2DeathCoinSkill = s.act2DeathCoinSkill || s.act2DeathCoinSkillTier >= 3
            fun readArray(key: String, consume: (JSONArray) -> Unit) { o.optJSONArray(key)?.let(consume) }
            readArray("heroes") { a ->
                val saved = mutableMapOf<String, Hero>(); for (i in 0 until a.length()) a.optJSONObject(i)?.let { val h = Hero.fromJson(it); saved[h.id] = h }
                s.heroes.forEachIndexed { i, default -> s.heroes[i] = saved.remove(default.id) ?: default }
                saved.values.forEach { s.heroes.add(it) }
            }
            s.clearedRifts.forEach { riftName ->
                HeroCatalog.all.filter { it.packId == "rift_${riftName.lowercase()}" }.forEach { definition ->
                    val hero = s.heroes.firstOrNull { it.id == definition.id }
                    if (hero != null && hero.copies <= 0) {
                        hero.copies = 1
                        hero.rarityCopies[RarityTier.COMMON.name] = 1
                        hero.active = true
                    }
                }
            }
            readArray("unlockedTomes") { a -> s.unlockedTomes.clear(); for (i in 0 until a.length()) s.unlockedTomes.add(a.optString(i)) }
            readArray("equippedTomes") { a -> s.equippedTomes.clear(); for (i in 0 until a.length()) s.equippedTomes.add(a.optString(i)) }
            readArray("tomeQuests") { a -> s.tomeQuests.clear(); for (i in 0 until a.length()) a.optJSONObject(i)?.let { s.tomeQuests.add(TomeQuest.fromJson(it)) } }
            o.optJSONObject("tomeRarities")?.let { rarities ->
                val keys = rarities.keys()
                while (keys.hasNext()) { val key = keys.next(); s.tomeRarities[key] = rarities.optString(key, "STANDARD") }
            }
            s.unlockedTomes.forEach { if (!s.tomeRarities.containsKey(it)) s.tomeRarities[it] = "STANDARD" }
            s.heroes.forEach { hero ->
                hero.bestRarity = RarityTier.fromName(hero.bestRarity).name
                hero.shinyCopies = hero.shinyCopies.coerceAtMost(hero.copies.coerceAtLeast(0))
                val normalizedCopies = mutableMapOf<String, Int>()
                hero.rarityCopies.forEach { (rarityName, count) ->
                    val normalized = RarityTier.fromName(rarityName).name
                    normalizedCopies[normalized] = (normalizedCopies[normalized] ?: 0) + count.coerceAtLeast(0)
                }
                hero.rarityCopies.clear()
                hero.rarityCopies.putAll(normalizedCopies)
            }
            val savedPack = PackType.values().firstOrNull { it.name == s.selectedPack }
            if (savedPack == null || !s.unlocks(savedPack)) s.selectedPack = PackType.BASIC.name
            readArray("accessories") { a -> s.accessories.clear(); for (i in 0 until a.length()) a.optJSONObject(i)?.let { s.accessories.add(Accessory.fromJson(it)) } }
            readArray("artifacts") { a -> s.artifacts.clear(); for (i in 0 until a.length()) a.optJSONObject(i)?.let { s.artifacts.add(LuckArtifact.fromJson(it)) } }
            (o.optJSONObject("skillTreeLevels") ?: o.optJSONObject("cursorUpgrade"))?.let { val c = CursorUpgrade.fromJson(it); s.cursorUpgrade.damageLevel = c.damageLevel; s.cursorUpgrade.radiusLevel = c.radiusLevel; s.cursorUpgrade.autoSlashLevel = c.autoSlashLevel; s.cursorUpgrade.packSpeedLevel = c.packSpeedLevel }
            readArray("quests") { a -> s.quests.clear(); for (i in 0 until a.length()) a.optJSONObject(i)?.let { s.quests.add(Quest.fromJson(it)) } }
            o.optJSONObject("heroLevels")?.let { levels -> s.heroes.forEach { h -> if (levels.has(h.id)) h.level = max(1, levels.optInt(h.id, h.level)) } }
            o.optJSONObject("heroKillCounts")?.let { counts -> s.heroes.forEach { h -> if (counts.has(h.id)) h.kills = max(0, counts.optInt(h.id, h.kills)) } }
            o.optJSONObject("tomeLevels")?.let { levels -> s.tomeQuests.forEach { q -> if (levels.has(q.tome)) q.durationLevel = max(0, levels.optInt(q.tome, q.durationLevel)) } }
            o.optJSONObject("questProgress")?.let { progress -> s.quests.forEach { q -> if (progress.has(q.id)) q.progress = max(0, progress.optInt(q.id, q.progress)) } }
            readArray("milestoneClaimed") { a -> s.collectionClaimed.clear(); for (i in 0 until a.length()) s.collectionClaimed.add(a.optInt(i)) }
            readArray("collectionClaimed") { a ->
                for (i in 0 until a.length()) {
                    val item = a.opt(i)
                    if (item is String) s.collectionRewardsClaimed.add(item)
                    else if (item is Number) s.collectionClaimed.add(item.toInt())
                }
            }
            readArray("unlockedHeroes") { a ->
                val unlocked = (0 until a.length()).map { a.optString(it) }.toSet()
                s.heroes.forEach { h ->
                    if (h.id in unlocked) { if (h.copies <= 0) h.copies = 1; if (h.rarityCopies.isEmpty()) h.rarityCopies[RarityTier.COMMON.name] = h.copies; h.active = true }
                    else { h.copies = 0; h.rarityCopies.clear(); h.active = false }
                }
            }
            o.optJSONObject("collection")?.let { c -> val keys = c.keys(); while (keys.hasNext()) { val k = keys.next(); s.collection[k] = c.optInt(k) } }
            readArray("collectionRewardsClaimed") { a -> s.collectionRewardsClaimed.clear(); for (i in 0 until a.length()) s.collectionRewardsClaimed.add(a.optString(i)) }
            // Migrate old saves: preserve owned starter heroes, and add every newly catalogued hero as locked.
            return s
        }
    }
}
