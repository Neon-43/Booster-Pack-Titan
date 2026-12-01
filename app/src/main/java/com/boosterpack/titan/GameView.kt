package com.boosterpack.titan

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*
import kotlin.random.Random

class GameView(
    private val activity: MainActivity,
    initialState: GameState,
    private val saves: SaveManager
) : View(activity) {
    var state: GameState = initialState
        private set

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rng = Random(System.currentTimeMillis())
    private var running = true
    private var lastNanos = System.nanoTime()
    private var elapsed = 0f
    private var autosave = 0f
    private var spawnClock = 0f
    private var packSwipe = 0f
    private var screenShake = 0f
    private var screenFlash = 0f
    private var reveal = false
    private var revealTitle = ""
    private var revealColor = Color.WHITE
    private var activeTab = 0
    private var toastText = "Protect the Titan Tower. Hold the line!"
    private var toastTime = 4f
    private var touchX = 0f
    private var touchY = 0f
    private var dragX = 0f
    private var dragY = 0f
    private val enemies = mutableListOf<Enemy>()
    private val fieldHeroes = mutableListOf<FieldHero>()
    private val particles = mutableListOf<Particle>()
    private val tomeCooldowns = mutableMapOf<String, Float>()
    private val activeTomeEffects = mutableListOf<TomeEffect>()
    private var bossSpawnedThisChapter = false
    private var bossKills = 0
    private var cursorAutoClock = 0f
    private var cursorX = 0f
    private var cursorY = 0f
    private var cursorVisible = false
    private var collectionChapterPage = 1
    private val damagePopups = mutableListOf<DamagePopup>()
    private val heroDamage = mutableMapOf<String, Float>()
    private val heroDamageNames = mutableMapOf<String, String>()
    private var selectedRift = RiftType.DEATH
    private var riftMode = false
    private var riftRewardClaimed = false
    private fun selectedPack(): PackType = PackType.values().firstOrNull { it.name == state.selectedPack } ?: PackType.BASIC

    init {
        isFocusable = true
        rebuildFieldHeroes()
        repeat(4) { spawnEnemy() }
    }

    fun replaceState(newState: GameState) {
        state = newState
        bossSpawnedThisChapter = false
        enemies.clear()
        particles.clear()
        activeTomeEffects.clear()
        rebuildFieldHeroes()
        invalidate()
    }

    fun stopLoop() {
        running = false
        saves.save(state)
    }

    fun startLoop() {
        running = true
        lastNanos = System.nanoTime()
        postInvalidateOnAnimation()
    }

    private fun rebuildFieldHeroes() {
        fieldHeroes.clear()
        var deployedUnits = 0
        val roster = state.activeHeroes().let { heroes ->
            if (riftMode && selectedRift == RiftType.NATURE) {
                heroes.sortedBy { if (it.id in setOf("nature_trex", "nature_amazon", "nature_ranger")) 0 else 1 }
            } else heroes
        }
        roster.forEach { hero ->
            if (riftMode && selectedRift == RiftType.NATURE && deployedUnits >= 5) return@forEach
            val variants = if (hero.rarityCopies.isNotEmpty()) hero.rarityCopies else mutableMapOf(hero.bestRarity to hero.copies.coerceAtLeast(1))
            val definition = HeroCatalog.byId(hero.id)
            var shinyRemaining = hero.shinyCopies
            variants.forEach { (rarityName, count) ->
                val rarity = RarityTier.fromName(rarityName)
                val foil = if (rarity == RarityTier.FOIL) definition?.foilStats() ?: FoilStats() else FoilStats()
                repeat(count.coerceAtLeast(0)) { copyIndex ->
                    if (riftMode && selectedRift == RiftType.NATURE && deployedUnits >= 5) return@repeat
                    deployedUnits++
                    val shiny = shinyRemaining > 0
                    if (shiny) shinyRemaining--
                    fieldHeroes.add(FieldHero(hero.id, hero.name, hero.color,
                        hero.maxHp * rarity.statMultiplier * foil.hpMultiplier * if (shiny) ShinyModifier().hpMultiplier else 1f,
                        hero.baseDamage * rarity.statMultiplier * foil.damageMultiplier * (1f + state.globalHeroBonus + state.accessoryAttack()) * if (shiny) ShinyModifier().attackMultiplier else 1f,
                        hero.attackSpeed * foil.attackSpeedMultiplier, hero.attackRange * foil.rangeMultiplier, hero.critDamage + state.accessoryCrit(),
                        hero.bashChance, hero.stunDuration, rarity, definition?.element ?: hero.element, definition?.role ?: hero.role,
                        critChance = (.12f + foil.critChanceBonus).coerceAtMost(.75f), damageReduction = foil.damageReductionBonus, shiny = shiny))
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = System.nanoTime()
        val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
        lastNanos = now
        if (running) update(dt)
        val save = canvas.save()
        if (screenShake > 0f) canvas.translate(rng.nextFloat() * screenShake - screenShake / 2f,
            rng.nextFloat() * screenShake - screenShake / 2f)
        drawBiome(canvas)
        when (activeTab) {
            0 -> drawBattle(canvas)
            1 -> drawPacks(canvas)
            2 -> drawHeroes(canvas)
            3 -> drawTomes(canvas)
            4 -> drawAscension(canvas)
            5 -> drawQuestsAndCollection(canvas)
            else -> drawSettings(canvas)
        }
        drawParticles(canvas)
        canvas.restoreToCount(save)
        if (screenFlash > 0f) {
            p.color = Color.argb((screenFlash * 100).toInt().coerceIn(0, 100), 255, 255, 255)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        }
        drawNavigation(canvas)
        if (running) postInvalidateOnAnimation()
    }

    private fun update(dt: Float) {
        elapsed += dt
        autosave += dt
        spawnClock += dt
        screenShake = max(0f, screenShake - dt * 24f)
        screenFlash = max(0f, screenFlash - dt * 2f)
        toastTime = max(0f, toastTime - dt)
        tomeCooldowns.keys.toList().forEach { key -> tomeCooldowns[key] = max(0f, (tomeCooldowns[key] ?: 0f) - dt) }
        activeTomeEffects.forEach { it.remaining = max(0f, it.remaining - dt) }
        activeTomeEffects.removeAll { it.remaining <= 0f }

        if (!state.runEnded && activeTab == 0) {
            state.packGeneratorProgress += dt
            if (state.packGeneratorProgress >= state.packGeneratorInterval) {
                state.packGeneratorProgress -= state.packGeneratorInterval
                state.addFreePack(selectedPack())
                announce("PACK GENERATOR: +1 FREE ${selectedPack().title.uppercase()}")
                saves.save(state)
            }
            cursorAutoClock += dt
            if (cursorAutoClock >= state.cursorUpgrade.autoSlashInterval) {
                cursorAutoClock = 0f
                autoCursorSlash()
            }
            val spawnInterval = (2.5f / (1f + state.chapter * 0.055f + state.wave * 0.008f)).coerceAtLeast(0.55f)
            if (spawnClock >= spawnInterval && enemies.size < 18) {
                spawnClock = 0f
                spawnEnemy()
            }
            updateEnemies(dt)
            updateHeroes(dt)
            updateTomes(dt)
            resolveDeaths()
            if (state.totalKills >= state.chapter * 12 && !bossSpawnedThisChapter) spawnBoss()
        }
        particles.forEach { it.life -= dt; it.x += it.vx * dt; it.y += it.vy * dt; it.vy += 40f * dt }
        particles.removeAll { it.life <= 0f }
        damagePopups.forEach { it.life -= dt; it.y -= 34f * dt }
        damagePopups.removeAll { it.life <= 0f }
        if (autosave >= 6f) {
            autosave = 0f
            saves.save(state)
        }
    }

    private fun spawnEnemy() {
        val chapterScale = 1.0.pow(0.0) * (1.22.pow((state.chapter - 1).coerceAtMost(40)))
        val waveScale = 1.0 + (state.wave - 1) * 0.035
        val biome = state.biome()
        val chapter = state.chapter
        val hp = (62f * chapterScale * waveScale).toFloat()
        val dmg = (9f * chapterScale * waveScale).toFloat()
        val speed = (24f * 1.075.pow((chapter - 1).coerceAtMost(40)) * (1.0 + state.wave * 0.012)).toFloat().coerceAtMost(220f)
        val archetype = when (chapter) {
            1 -> if (rng.nextFloat() < .68f) EnemyArchetype("Goblin", 0xFF65B85D.toInt(), Element.NATURE, 1f, 1f) else EnemyArchetype("Hobgoblin", 0xFFB87945.toInt(), Element.NATURE, 1.65f, .82f)
            2 -> if (rng.nextBoolean()) EnemyArchetype("Mutated Brute", 0xFFB45D76.toInt(), Element.FIRE, 2.1f, .78f) else EnemyArchetype("Spore Horror", 0xFF8D9E48.toInt(), Element.NATURE, 1.7f, 1.12f)
            3 -> if (rng.nextBoolean()) EnemyArchetype("Undead Soldier", 0xFF9AA4B5.toInt(), Element.SHADOW, 1.8f, .92f) else EnemyArchetype("Crypt Wraith", 0xFF8C79C9.toInt(), Element.SHADOW, 1.35f, 1.25f)
            else -> EnemyArchetype(if (riftMode) "${selectedRift.title} Warden" else biome.enemy, if (riftMode) selectedRift.color else biome.accent, if (riftMode) selectedRift.element else biome.enemyElement, 1.6f, 1.05f)
        }
        val enemyHp = hp * archetype.hpScale
        val enemyDamage = dmg * archetype.damageScale
        enemies.add(Enemy(width * 0.96f, height * (0.35f + rng.nextFloat() * 0.35f),
            enemyHp, enemyHp, enemyDamage, speed, false, archetype.name, archetype.color,
            element = if (riftMode) selectedRift.element else archetype.element))
    }

    private fun spawnBoss() {
        bossSpawnedThisChapter = true
        val scale = 1.22.pow((state.chapter - 1).coerceAtMost(40)).toFloat()
        val hp = 850f * scale
        val boss = when (state.chapter) {
            1 -> Triple("Orc", 0xFFB66A3B.toInt(), Element.NATURE)
            2 -> Triple("Eat Queen", 0xFF9B4E83.toInt(), Element.NATURE)
            3 -> Triple("Lich King", 0xFF7D79D8.toInt(), Element.SHADOW)
            else -> Triple(if (riftMode) "${selectedRift.title} Sovereign" else "${state.biome().title} Titan", if (riftMode) selectedRift.color else 0xFFFFC85A.toInt(), if (riftMode) selectedRift.element else Element.SHADOW)
        }
        enemies.add(Enemy(width * 0.95f, height * 0.46f, hp, hp,
            48f * scale, 15f + state.chapter, true, boss.first, boss.second, element = boss.third))
        announce("${boss.first.uppercase()} ARRIVES!")
        screenShake = 10f
    }

    private fun updateEnemies(dt: Float) {
        val towerX = width * 0.12f
        enemies.forEach { e ->
            if (e.boss && e.name == "Lich King" && e.phase == 1 && e.hp <= e.maxHp * .5f) {
                e.phase = 2
                e.darkAura = true
                e.speed *= 1.65f
                e.damage *= 1.45f
                e.color = 0xFF38245F.toInt()
                e.heroAttackCooldown = 0f
                announce("LICH KING AWAKENED — PHASE 2!")
                screenFlash = .72f
                screenShake = 18f
                repeat(35) { particles.add(Particle(e.x + rng.nextFloat() * 100f - 50f, e.y + rng.nextFloat() * 100f - 50f, 0xFF9B75FF.toInt(), "lich-aura")) }
            }
            if (e.bleedRemaining > 0f) {
                val bleedTick = min(dt, e.bleedRemaining)
                e.hp -= e.bleedPerSecond * bleedTick
                e.bleedRemaining = max(0f, e.bleedRemaining - bleedTick)
            }
            if (e.stun > 0f) e.stun = max(0f, e.stun - dt)
            else {
                e.x -= e.speed * dt
                e.bob += dt * 3f
            }
            if (e.x <= towerX + 42f) {
                val teamDefense = (fieldHeroes.maxOfOrNull { it.damageReduction } ?: 0f).coerceIn(0f, .5f)
                val incomingDamage = if (state.isAct2HardGateActive() && state.chapter >= 5) 999_999_999f else e.damage
                state.towerHp -= incomingDamage * dt * 2.5f * (1f - teamDefense)
                e.x = towerX + 45f
                e.heroAttackCooldown = max(0f, e.heroAttackCooldown - dt)
                if (e.heroAttackCooldown <= 0f && fieldHeroes.isNotEmpty()) {
                    e.heroAttackCooldown = 1f
                    val targetHero = fieldHeroes.randomOrNull(rng)
                    if (targetHero != null) {
                        val incoming = e.damage * 2.5f * (1f - targetHero.damageReduction).coerceAtLeast(.1f)
                        targetHero.currentHp -= incoming
                        damagePopups.add(DamagePopup(width * .32f, height * .28f, "-${incoming.toInt()}", 0xFFFF8A9B.toInt()))
                        if (targetHero.currentHp <= 0f) {
                            fieldHeroes.remove(targetHero)
                            val definition = HeroCatalog.byId(targetHero.id)
                            if (state.act2DeathCoinSkill && targetHero.rarity == RarityTier.COMMON && definition?.chapter == 2) {
                                val earned = state.act2DeathCoinSkillTier.coerceAtLeast(1)
                                state.deathCoinsThisRun += earned
                                announce("COMMON HERO LOST: +$earned TEMP DEATH COIN${if (earned == 1) "" else "S"}")
                            } else announce("${targetHero.name.uppercase()} WAS DEFEATED")
                        }
                    }
                }
                if (state.towerHp <= 0f) {
                    state.towerHp = 0f
                    state.runEnded = true
                    state.nextRunTemporaryCoins = state.deathCoinsThisRun
                    state.activeRunTemporaryCoins = 0L
                    state.coins = state.coins.coerceAtMost(state.coinCap)
                    announce("TOWER FALLEN — LOOT SECURED: ${state.coins} COINS")
                    saves.save(state)
                }
            }
        }
    }

    private fun updateHeroes(dt: Float) {
        fieldHeroes.forEach { hero ->
            hero.cooldown -= dt
            hero.specialCooldown -= dt
            hero.bob += dt * 3f
            if (enemies.isNotEmpty() && hero.specialCooldown <= 0f) {
                when (hero.id) {
                    "nature_trex" -> {
                        enemies.forEach { it.stun = max(it.stun, 15f) }
                        hero.specialCooldown = 30f
                        announce("T-REX ROAR — ALL ENEMIES STUNNED!")
                        screenShake = max(screenShake, 8f)
                    }
                    "nature_amazon" -> {
                        val target = enemies.minByOrNull { it.x }
                        if (target != null) {
                            target.bleedPerSecond = max(target.bleedPerSecond, hero.damage * .12f)
                            target.bleedRemaining = max(target.bleedRemaining, 5f)
                            hero.specialCooldown = 4f
                            particles.add(Particle(target.x, target.y, 0xFFFF5F78.toInt(), "bleed"))
                        }
                    }
                    "nature_ranger" -> {
                        val targets = enemies.sortedBy { it.x }
                        targets.forEach { target ->
                            val arrowDamage = hero.damage * 2.8f
                            target.hp -= arrowDamage
                            heroDamage[hero.id] = (heroDamage[hero.id] ?: 0f) + arrowDamage
                            heroDamageNames[hero.id] = hero.name
                            particles.add(Particle(target.x, target.y, 0xFFB8F27A.toInt(), "piercing-arrow"))
                        }
                        hero.specialCooldown = 10f
                    }
                }
            }
            if (hero.cooldown <= 0f && enemies.isNotEmpty()) {
                val towerX = width * 0.12f
                val target = enemies.filter { abs(it.x - (towerX + 130f)) <= hero.range + 500f }
                    .minByOrNull { it.x }
                if (target != null) {
                    val crit = rng.nextFloat() < hero.critChance
                    val bash = rng.nextFloat() < hero.bashChance
                    val elemental = hero.element.multiplierAgainst(target.element)
                    val damage = hero.damage * (if (crit) hero.crit else 1f) * (1f + state.globalHeroBonus) * elemental
                    target.hp -= damage
                    heroDamage[hero.id] = (heroDamage[hero.id] ?: 0f) + damage
                    heroDamageNames[hero.id] = hero.name
                    if (elemental != 1f) damagePopups.add(DamagePopup(target.x, target.y - 20f, "${if (elemental > 1f) "WEAK! " else "RESIST "}${damage.toInt()}", if (elemental > 1f) 0xFFFFD36B.toInt() else 0xFF8DBBFF.toInt()))
                    if (bash) target.stun = max(target.stun, hero.stunDuration)
                    hero.cooldown = (1f / hero.attackSpeed).coerceAtLeast(0.18f)
                    particles.add(Particle(target.x, target.y, hero.color, "slash"))
                    if (crit) particles.add(Particle(target.x, target.y - 24f, 0xFFFFE17D.toInt(), "crit"))
                }
            }
        }
    }

    private fun updateTomes(dt: Float) {
        state.equippedTomes.toList().forEach { key ->
            val type = runCatching { TomeType.valueOf(key) }.getOrNull() ?: return@forEach
            if (enemies.isNotEmpty() && (tomeCooldowns[key] ?: 0f) <= 0f) {
                val target = enemies.random(rng)
                val quest = state.tomeQuests.find { it.tome == key }
                val rarity = state.tomeRarity(key)
                val durationScale = 1f + (quest?.durationLevel ?: 0) * .10f
                val radiusScale = 1f + (quest?.radiusLevel ?: 0) * .12f
                val damageScale = 1f + (quest?.damageLevel ?: 0) * .15f
                val spellDuration = type.baseDurationSeconds * durationScale * (rarity?.durationMultiplier ?: 1f)
                val radius = 175f * radiusScale * (rarity?.radiusMultiplier ?: 1f)
                val screenWide = rarity == TomeRarity.TITANIC_ETHEREAL
                activeTomeEffects.add(TomeEffect(target.x, target.y, radius, spellDuration, spellDuration, rarity?.color ?: type.element.color, screenWide))
                val targets = if (screenWide) enemies.toList() else enemies.filter { hypot(it.x - target.x, it.y - target.y) <= radius }
                targets.forEach { enemy ->
                    val elemental = type.element.multiplierAgainst(enemy.element)
                    val damage = type.baseDamage * (1f + state.chapter * 0.12f) *
                        (rarity?.damageMultiplier ?: 1f) * damageScale * elemental
                    enemy.hp -= damage
                    val popupColor = when {
                        screenWide -> 0xFFFFD76A.toInt()
                        elemental > 1f -> 0xFFFFD36B.toInt()
                        elemental < 1f -> 0xFF8DBBFF.toInt()
                        else -> rarity?.color ?: type.element.color
                    }
                    damagePopups.add(DamagePopup(enemy.x, enemy.y - 18f, "${damage.toInt()}${if (elemental > 1f) "!" else if (elemental < 1f) " RES" else ""}", popupColor))
                }
                val tomeColors = if (screenWide) intArrayOf(0xFFFFD76A.toInt(), 0xFFFF78D0.toInt(), 0xFF7CEBFF.toInt(), 0xFFB18CFF.toInt()) else intArrayOf(rarity?.color ?: type.element.color)
                val visualLife = (.55f * (spellDuration / type.baseDurationSeconds)).coerceIn(.55f, 4f)
                repeat(if (screenWide) 90 else 18) {
                    val color = tomeColors[it % tomeColors.size]
                    val spread = if (screenWide) max(width, height).toFloat() else radius
                    particles.add(Particle(target.x + rng.nextFloat() * spread - spread / 2f,
                        target.y + rng.nextFloat() * spread - spread / 2f, color,
                        if (screenWide) "titanic-galaxy" else type.name.lowercase(),
                        life = visualLife, maxLife = visualLife))
                }
                quest?.let { it.triggers++ }
                tomeCooldowns[key] = (type.baseCooldown * (1f - state.accessoryCdr()).coerceAtLeast(0.35f))
                screenShake = max(screenShake, if (screenWide) 22f else if (type == TomeType.METEOR) 12f else 5f)
                if (screenWide) screenFlash = max(screenFlash, .42f)
                val tierLabel = rarity?.title?.uppercase() ?: "STANDARD"
                announce("${tierLabel} ${type.title.uppercase()}!")
            }
        }
    }

    private fun resolveDeaths() {
        enemies.filter { it.hp <= 0f }.toList().forEach { enemy ->
            enemies.remove(enemy)
            particles.add(Particle(enemy.x, enemy.y, enemy.color, "burst"))
            if (enemy.boss) {
                state.rainbowGems += 35 + state.chapter * 5
                if (riftMode) {
                    val reward = when (selectedRift) { RiftType.DEATH -> 3; RiftType.EXOTIC -> 5; RiftType.LIFE -> 4; RiftType.NATURE -> 4 }
                    state.clearRift(selectedRift)
                    state.addRiftCurrency(selectedRift, 25L * reward)
                    state.rainbowGems += reward * 5
                    state.titanCores += reward
                    state.addCoins((120L * reward))
                    val relic = when (selectedRift) {
                        RiftType.DEATH -> Accessory("rift_death_sigil", "Gravebound Sigil", .12f, .08f, .05f)
                        RiftType.EXOTIC -> Accessory("rift_exotic_core", "Exotic Core", .10f, .12f, .08f)
                        RiftType.LIFE -> Accessory("rift_life_bloom", "Everlife Bloom", .08f, .05f, .14f)
                        RiftType.NATURE -> Accessory("rift_nature_heart", "Worldroot Heart", .14f, .06f, .07f)
                    }
                    if (state.accessories.none { it.id == relic.id }) state.accessories.add(relic)
                    riftRewardClaimed = true
                    announce("${selectedRift.title.uppercase()} CLEARED • ${relic.name.uppercase()} FOUND!")
                }
                if (riftMode) {
                    riftMode = false
                    riftRewardClaimed = false
                    state.chapter = 4
                    state.wave = 1
                } else if (state.chapter == 3) {
                    state.act1LichKingDefeated = true
                    state.chapter = 4
                    state.wave = 1
                    riftMode = false
                    riftRewardClaimed = false
                    announce("ACT 1 COMPLETE — FOUR RIFTS UNLOCKED!")
                } else {
                    state.chapter++
                    state.wave = 1
                    state.enterNewAreaOrRift()
                }
                state.titanCores += 2 + state.chapter / 2
                state.addCoins((500L * state.coinMultiplier).toLong())
                state.towerHp = min(state.towerMaxHp, state.towerHp + state.towerMaxHp * 0.35f)
                bossSpawnedThisChapter = false
                state.quests.find { it.id == "boss_3" }?.let { it.progress++ }
                state.quests.find { it.id == "reach_3" }?.let { it.progress = max(it.progress, min(it.goal, state.chapter)) }
                announce("BOSS DEFEATED! +RAINBOW GEMS +TITAN CORES")
                screenFlash = 1f
            } else {
                if (riftMode) state.addRiftCurrency(selectedRift, 1L + if (enemy.name.contains("Warden", true)) 1L else 0L)
                state.totalKills++
                state.addCoins((12L * state.coinMultiplier).toLong())
                state.heroes.filter { it.active }.forEach { it.registerKill() }
                state.quests.find { it.id == "slay_50" }?.let { it.progress = min(it.goal, it.progress + 1) }
                if (state.totalKills % 12 == 0) state.wave++
            }
        }
        if (state.runEnded) {
            // The run ends at zero tower HP; accumulated coins and currencies remain saved.
            saves.save(state)
        }
    }

    private fun drawBiome(c: Canvas) {
        val biome = state.biome()
        val riftTop = if (riftMode) selectedRift.sky else biome.sky
        val riftGround = if (riftMode) selectedRift.ground else biome.ground
        p.shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
            intArrayOf(riftTop, riftGround, 0xFF111426.toInt()), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        p.shader = null
        // Abstract biome silhouettes and ambient motes, all rendered procedurally.
        for (i in 0..9) {
            val x = i * width / 9f
            val h = 25f + (i % 4) * 13f
            p.color = (biome.accent and 0x00FFFFFF) or 0x55000000
            when (state.chapter % 5) {
                1 -> c.drawCircle(x, height * 0.58f, h, p)
                2 -> c.drawPath(Path().apply { moveTo(x - h, height * .7f); lineTo(x, height * .7f - h * 2); lineTo(x + h, height * .7f); close() }, p)
                3 -> c.drawRect(x - h / 2, height * .55f - h, x + h / 2, height * .7f, p)
                4 -> c.drawCircle(x, height * .5f, h * .65f, p)
                else -> c.drawRect(x - h, height * .5f, x + h, height * .7f, p)
            }
        }
        p.color = 0x33FFFFFF
        for (i in 0..18) c.drawCircle((i * 83f + elapsed * (8 + i % 5)) % width,
            height * (0.15f + (i % 7) * .07f), 1.5f + (i % 3), p)
    }

    private fun drawHeader(c: Canvas, title: String) {
        panel(c, 12f, 10f, width - 12f, 62f, 0xE817162C.toInt())
        label(c, title, 26f, 42f, 23f, Color.WHITE, true)
        label(c, "● ${state.coins}", width * .48f, 38f, 15f, 0xFFFFD36B.toInt(), true)
        label(c, "✦ ${state.rainbowGems}", width * .69f, 38f, 15f, 0xFF8DEBFF.toInt(), true)
        label(c, "◆ ${state.titanCores}", width * .86f, 38f, 15f, 0xFFFFA6F4.toInt(), true)
    }

    private fun drawBattle(c: Canvas) {
        drawHeader(c, "CH ${state.chapter} • ${state.biome().title.uppercase()}")
        if (state.cursedCursorActive) label(c, "☠ CURSED CURSOR — NEXT PACK SACRIFICES HEROES", width * .5f, 264f, 10f, 0xFFFF7F9B.toInt(), true, true)
        label(c, "WAVE ${state.wave}     KILLS ${state.totalKills}     ${if (riftMode) selectedRift.title.uppercase() else state.biome().enemyElement.title.uppercase() + " ENEMIES"}", 24f, 91f, 11f, if (riftMode) selectedRift.color else state.biome().enemyElement.color, true)
        if (state.chapter > 3) {
            drawRiftSelector(c)
            drawAct2Selector(c)
        } else if (state.pendingTowerHpUpgrade || state.towerHpUpgradeOptions > 0) {
            panel(c, width * .22f, 112f, width * .78f, 143f, 0xD94B6B3F.toInt(), 7f)
            label(c, "TOWER MAX HP +100%  •  ${state.towerHpUpgradeOptions} AVAILABLE",
                width * .5f, 131f, 8f, 0xFFE2FFD4.toInt(), true, true)
        }
        drawDamageTracker(c)
        val towerX = width * .12f
        val towerY = height * .48f
        drawTower(c, towerX, towerY)
        activeTomeEffects.forEach { effect ->
            val alpha = (75f * (effect.remaining / effect.duration.coerceAtLeast(.1f))).toInt().coerceIn(0, 75)
            p.color = (effect.color and 0x00FFFFFF) or (alpha shl 24)
            if (effect.screenWide) c.drawRect(0f, 0f, width.toFloat(), height.toFloat() - 48f, p)
            else c.drawCircle(effect.x, effect.y, effect.radius, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.5f
            p.color = effect.color
            if (effect.screenWide) c.drawRect(5f, 5f, width.toFloat() - 5f, height.toFloat() - 53f, p)
            else c.drawCircle(effect.x, effect.y, effect.radius, p)
            p.style = Paint.Style.FILL
        }
        drawPackGenerator(c, width * .82f, height * .29f)
        fieldHeroes.forEachIndexed { i, h ->
            val x = width * (.25f + (i % 3) * .075f) + sin(elapsed + i) * 8f
            val y = height * (.36f + (i % 3) * .13f) + sin(h.bob) * 5f
            if (h.rarity.glowRadius > 0f) { p.style = Paint.Style.STROKE; p.strokeWidth = 2f + h.rarity.glowRadius / 12f; p.color = h.rarity.color; c.drawCircle(x, y, 23f + h.rarity.glowRadius, p); p.style = Paint.Style.FILL }
            drawHero(c, x, y, h)
        }
        enemies.forEach { drawEnemy(c, it) }
        damagePopups.forEach { popup -> p.color = popup.color; p.textSize = 13f; p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); p.textAlign = Paint.Align.CENTER; c.drawText(popup.text, popup.x, popup.y, p) }
        panel(c, 22f, height - 76f, width - 22f, height - 25f, 0xDD15152B.toInt())
        label(c, "TOWER HP ${state.towerHp.toInt()} / ${state.towerMaxHp.toInt()}", 34f, height - 55f, 13f, 0xFFFFD6A1.toInt(), true)
        bar(c, 34f, height - 46f, width * .48f, 8f, state.towerHp / state.towerMaxHp, 0xFF63E59B.toInt())
        label(c, "AUTO DEFEND • TITAN CURSOR LV ${state.cursorUpgrade.damageLevel}", width * .72f, height - 48f, 11f, 0xFFBCEBFF.toInt(), true, true)
        if (cursorVisible) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = 0xAA8DEBFF.toInt()
            c.drawCircle(cursorX, cursorY, state.cursorUpgrade.radius, p)
            c.drawLine(cursorX - 24f, cursorY - 24f, cursorX + 24f, cursorY + 24f, p)
            c.drawLine(cursorX + 24f, cursorY - 24f, cursorX - 24f, cursorY + 24f, p)
            p.style = Paint.Style.FILL
        }
        if (toastTime > 0f) label(c, toastText, width / 2f, height * .19f, 17f, 0xFFFFE49A.toInt(), true, true)
        if (state.runEnded) {
            panel(c, width * .25f, height * .27f, width * .75f, height * .68f, 0xF01A122D.toInt())
            label(c, "TOWER DESTROYED", width / 2f, height * .38f, 23f, 0xFFFF8585.toInt(), true, true)
            label(c, "Run loot: ${state.coins} coins • ${state.rainbowGems} gems", width / 2f, height * .48f, 14f, Color.WHITE, false, true)
            actionButton(c, width * .39f, height * .55f, width * .61f, height * .64f, "REPAIR & RETRY")
        }
    }

    private fun drawDamageTracker(c: Canvas) {
        val ranked = fieldHeroes.distinctBy { it.id }.map { hero ->
            Triple(hero.id, hero.name, heroDamage[hero.id] ?: 0f)
        }.sortedByDescending { it.third }
        val left = width - 142f
        val top = if (state.chapter > 3) 145f else 73f
        panel(c, left, top, width - 8f, top + 24f + ranked.size * 14f, 0xD91A1730.toInt(), 8f)
        label(c, "DAMAGE DEALT", left + 8f, top + 15f, 9f, 0xFFFFD88C.toInt(), true)
        ranked.forEachIndexed { index, entry ->
            val y = top + 28f + index * 14f
            p.color = fieldHeroes.firstOrNull { it.id == entry.first }?.color ?: 0xFF8D75FF.toInt()
            c.drawCircle(left + 11f, y - 3f, 3.5f, p)
            label(c, entry.second.take(12), left + 20f, y, 7f, Color.WHITE, false)
            p.textAlign = Paint.Align.RIGHT; p.textSize = 7f; p.color = 0xFF9DECC7.toInt()
            c.drawText(entry.third.toInt().toString(), width - 15f, y, p)
        }
        if (ranked.isEmpty()) label(c, "No active heroes", left + 8f, top + 31f, 8f, 0xFFBFC1DD.toInt())
    }

    private fun drawRiftSelector(c: Canvas) {
        RiftType.values().forEachIndexed { i, rift ->
            val left = i * width / 4f + 2f
            val right = (i + 1) * width / 4f - 2f
            panel(c, left, 101f, right, 137f, if (riftMode && selectedRift == rift) rift.color else 0xD91A1730.toInt(), 7f)
            label(c, rift.title.uppercase(), (left + right) / 2f, 123f, 8f, Color.WHITE, true, true)
        }
        label(c, "APPLES ${state.apples}   SKULLS ${state.skulls}   GLITCHES ${state.glitches}   ORBS ${state.vitalityOrbs}",
            width * .5f, 138f, 7f, 0xFFE8D9FF.toInt(), true, true)
    }

    private fun drawAct2Selector(c: Canvas) {
        val labels = listOf("ACT 2 CH1", "ACT 2 CH2", "ACT 2 CH3", "ACT 2 CH4")
        labels.forEachIndexed { i, text ->
            val left = i * width / 4f + 3f
            val right = (i + 1) * width / 4f - 3f
            val unlocked = state.canEnterAct2Chapter(i + 1)
            panel(c, left, 146f, right, 179f,
                if (unlocked) 0xD92B6549.toInt() else 0xD91A1730.toInt(), 6f)
            label(c, text, (left + right) / 2f, 167f, 8f,
                if (unlocked) 0xFFB9FFD0.toInt() else 0xFF777788.toInt(), true, true)
        }
        panel(c, width * .22f, 184f, width * .78f, 213f, 0xD936285E.toInt(), 7f)
        label(c, "ENTER ACT 2", width * .5f, 203f, 10f, 0xFFFFD36B.toInt(), true, true)
        panel(c, width * .22f, 218f, width * .78f, 244f,
            if (state.towerHpUpgradeOptions > 0 || state.pendingTowerHpUpgrade) 0xD94B6B3F.toInt() else 0xD91A1730.toInt(), 7f)
        label(c, "TOWER MAX HP +100%  •  ${state.towerHpUpgradeOptions} AVAILABLE",
            width * .5f, 236f, 8f, 0xFFE2FFD4.toInt(), true, true)
    }

    private fun drawPackGenerator(c: Canvas, x: Float, y: Float) {
        panel(c, x - 48f, y - 34f, x + 48f, y + 38f, 0xE51A1834.toInt(), 10f)
        p.color = 0xFF8D75FF.toInt()
        c.drawRoundRect(x - 27f, y - 23f, x + 27f, y + 18f, 7f, 7f, p)
        p.color = 0xFFFFD76A.toInt()
        c.drawRect(x - 17f, y - 30f, x + 17f, y - 22f, p)
        label(c, "PACK GEN", x, y + 52f, 9f, Color.WHITE, true, true)
        label(c, "LV ${state.packGeneratorLevel} • ${(state.packGeneratorInterval - state.packGeneratorProgress).coerceAtLeast(0f).toInt()}s", x, y + 66f, 8f, 0xFFFFD88C.toInt(), true, true)
        label(c, "TAP TO UPGRADE", x, y + 80f, 7f, 0xFFBCEBFF.toInt(), false, true)
        bar(c, x - 35f, y + 88f, 70f, 5f, state.packGeneratorProgress / state.packGeneratorInterval, 0xFF8DEBFF.toInt())
    }

    private fun drawTower(c: Canvas, x: Float, y: Float) {
        p.color = 0xFF22233F.toInt()
        c.drawOval(x - 46f, y + 65f, x + 46f, y + 80f, p)
        p.color = 0xFF6D70A5.toInt()
        c.drawRoundRect(x - 35f, y - 75f, x + 35f, y + 68f, 12f, 12f, p)
        p.color = 0xFF9EA7D8.toInt()
        c.drawRect(x - 25f, y - 90f, x + 25f, y - 72f, p)
        p.color = 0xFFFFD36B.toInt()
        c.drawCircle(x, y - 30f, 14f + sin(elapsed * 3f) * 2f, p)
        label(c, "TITAN", x, y + 98f, 11f, Color.WHITE, true, true)
    }

    private fun drawHero(c: Canvas, x: Float, y: Float, hero: FieldHero) {
        val color = hero.color
        if (hero.shiny) {
            p.color = ShinyModifier().sparkleColor
            val sparkle = 25f + sin(elapsed * 8f) * 4f
            c.drawCircle(x, y - 18f, sparkle, p)
            c.drawCircle(x - 22f, y - 28f, 3f + sin(elapsed * 11f) * 1.5f, p)
            c.drawCircle(x + 23f, y + 8f, 3f + cos(elapsed * 9f) * 1.5f, p)
        }
        p.color = color
        val elementAura = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = hero.element.color; alpha = 55 }
        c.drawCircle(x, y, 17f + hero.rarity.glowRadius * .25f, elementAura)
        val rarityAura = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = hero.rarity.color; alpha = if (hero.rarity == RarityTier.COMMON) 35 else 90 }
        c.drawCircle(x, y, 21f + hero.rarity.glowRadius * .35f, rarityAura)
        val silhouette = hero.id.fold(0) { total, ch -> total + ch.code } % 7
        when (hero.role) {
            HeroRole.TANK -> c.drawRoundRect(x - 14f - silhouette, y - 10f, x + 14f + silhouette, y + 27f, 4f + silhouette, 4f + silhouette, p)
            HeroRole.ROGUE, HeroRole.ASSASSIN -> c.drawPath(Path().apply { moveTo(x, y - 31f - silhouette); lineTo(x + 10f + silhouette, y - 5f); lineTo(x + 8f, y + 26f); lineTo(x - 8f, y + 26f); lineTo(x - 10f - silhouette, y - 5f); close() }, p)
            HeroRole.MAGE, HeroRole.SPELLCASTER, HeroRole.SUPPORT -> c.drawPath(Path().apply { moveTo(x, y - 34f - silhouette); lineTo(x + 13f + silhouette, y + 24f); lineTo(x, y + 17f - silhouette); lineTo(x - 13f - silhouette, y + 24f); close() }, p)
            else -> c.drawRoundRect(x - 10f - silhouette, y - 12f, x + 10f + silhouette, y + 25f, 5f + silhouette, 5f + silhouette, p)
        }
        c.drawCircle(x, y - 22f, if (hero.role == HeroRole.MAGE) 9f else 11f, p)
        p.color = Color.WHITE
        c.drawCircle(x - 4f, y - 22f, 1.8f, p); c.drawCircle(x + 4f, y - 22f, 1.8f, p)
        p.color = hero.element.color; p.strokeWidth = 2f + (silhouette % 4); p.style = Paint.Style.STROKE
        when (hero.role) {
            HeroRole.ARCHER -> { c.drawLine(x + 15f, y - 22f, x + 25f + silhouette, y + 18f, p); c.drawLine(x + 12f, y - 5f, x + 29f, y - 5f, p) }
            HeroRole.ROGUE, HeroRole.ASSASSIN -> { c.drawLine(x - 22f, y - 13f, x - 34f - silhouette, y + 9f, p); c.drawLine(x + 20f, y - 12f, x + 31f, y + 6f + silhouette, p) }
            HeroRole.MAGE, HeroRole.SPELLCASTER, HeroRole.SUPPORT -> { c.drawCircle(x + 21f, y - 17f, 5f + silhouette, p); c.drawLine(x + 21f, y - 12f, x + 21f, y + 20f, p) }
            else -> { c.drawLine(x + 15f, y - 13f, x + 25f + silhouette, y + 13f, p); c.drawLine(x - 14f, y - 7f, x - 26f, y + 9f + silhouette, p) }
        }
        p.style = Paint.Style.FILL
        if (hero.shiny) {
            p.color = ShinyModifier().sparkleColor
            val twinkle = 2f + (sin(elapsed * 12f + x) + 1f) * 2f
            c.drawCircle(x - 19f, y - 30f, twinkle, p)
            c.drawCircle(x + 20f, y - 4f, twinkle * .8f, p)
            c.drawCircle(x + 3f, y - 43f, twinkle * .7f, p)
        }
        val barWidth = 42f
        bar(c, x - barWidth / 2f, y - 54f, barWidth, 5f, hero.currentHp / hero.hp, 0xFF62E89B.toInt())
        val cooldownRatio = 1f - (hero.cooldown / (1f / hero.attackSpeed).coerceAtLeast(.18f)).coerceIn(0f, 1f)
        bar(c, x - barWidth / 2f, y + 34f, barWidth, 4f, cooldownRatio, 0xFFB56BFF.toInt())
        if (hero.currentHp < hero.hp) label(c, "${hero.currentHp.toInt()}", x, y - 58f, 7f, Color.WHITE, true, true)
    }

    private fun drawEnemy(c: Canvas, e: Enemy) {
        val bob = sin(e.bob) * 4f
        val r = if (e.boss) 38f else 21f
        p.color = e.color
        c.drawCircle(e.x, e.y + bob, r, p)
        p.color = 0xFFFFE8D0.toInt()
        c.drawCircle(e.x - r * .3f, e.y - 3f + bob, 3.5f, p)
        c.drawCircle(e.x + r * .3f, e.y - 3f + bob, 3.5f, p)
        p.color = 0xFF321B35.toInt()
        c.drawOval(e.x - 10f, e.y + 7f + bob, e.x + 10f, e.y + 14f + bob, p)
        bar(c, e.x - r, e.y - r - 13f + bob, 2f * r, 6f, e.hp / e.maxHp, if (e.boss) 0xFFFFD36B.toInt() else 0xFF72E69B.toInt())
        if (e.boss) {
            if (e.darkAura) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = 0xAA9B75FF.toInt()
                c.drawCircle(e.x, e.y + bob, r + 13f + sin(elapsed * 7f) * 3f, p); p.style = Paint.Style.FILL
            }
            label(c, if (e.name == "Lich King") "LICH KING • PHASE ${e.phase}" else "${e.name.uppercase()} • BOSS", e.x, e.y - r - 20f + bob, 10f, 0xFFFFD36B.toInt(), true, true)
        } else label(c, e.name, e.x, e.y - r - 20f + bob, 8f, 0xFFE7E9F7.toInt(), true, true)
    }

    private fun drawPacks(c: Canvas) {
        drawHeader(c, "BOOSTER PACK SHOP")
        PackType.values().forEachIndexed { i, pack ->
            val w = width / 4f
            val left = i * w + 3f
            val unlocked = state.unlocks(pack)
            panel(c, left, 70f, left + w - 6f, 113f,
                if (selectedPack() == pack) 0xFF6848B7.toInt() else 0xDD1B1A32.toInt(), 7f)
            label(c, pack.title.uppercase(), left + w / 2f, 88f, 8f, if (unlocked) pack.color else 0xFF777789.toInt(), true, true)
            label(c, if (unlocked) "${pack.cost} COINS" else "AREA ${pack.unlockChapter}", left + w / 2f, 102f, 8f, Color.WHITE, false, true)
        }
        label(c, "COINS ${state.coins}/${state.effectiveCoinCap} • ${PackCatalog.heroes(selectedPack()).size} HEROES • MAX ${selectedPack().maxRarity.title.uppercase()}", width / 2f, 128f, 9f, 0xFFE1E3FF.toInt(), false, true)
        val cx = width / 2f
        val cy = height * .43f
        if (!reveal) {
            p.shader = LinearGradient(cx - 100f, cy - 125f, cx + 100f, cy + 125f,
                intArrayOf(0xFF713BC7.toInt(), 0xFF243F91.toInt(), 0xFFB64FC7.toInt()), null, Shader.TileMode.CLAMP)
            val packShape = Path().apply { moveTo(cx - 88f, cy - 120f); lineTo(cx + 88f, cy - 120f); lineTo(cx + 98f, cy + 120f); lineTo(cx - 98f, cy + 120f); close() }
            c.drawPath(packShape, p); p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = 4f; p.color = 0xFFFFD66E.toInt(); c.drawPath(packShape, p); p.style = Paint.Style.FILL
            label(c, "TITAN", cx, cy - 25f, 36f, Color.WHITE, true, true)
            label(c, selectedPack().title.uppercase(), cx, cy + 15f, 15f, selectedPack().color, true, true)
            label(c, "${PackCatalog.heroes(selectedPack()).size} HEROES IN THIS POOL", cx, cy + 40f, 9f, 0xFFDCE5FF.toInt(), false, true)
            label(c, "✦ RIP TO REVEAL ✦", cx, cy + 68f, 13f, Color.WHITE, true, true)
            if (packSwipe > 0f) { p.color = 0xDDAEFAFF.toInt(); p.strokeWidth = 6f; c.drawLine(cx - 95f, cy - 115f + packSwipe * 230f, cx + 95f, cy - 115f + packSwipe * 230f, p) }
            label(c, "${selectedPack().cost} COINS • FREE PACKS ${state.availableFreePacks(selectedPack())}", cx, height - 126f, 12f, 0xFFFFD66E.toInt(), true, true)
            label(c, "BOOSTER BOX: 5 COINS • 3 ${selectedPack().title.uppercase()}S", cx, height - 105f, 9f, 0xFFBCEBFF.toInt(), true, true)
            label(c, "SHINY: 1/100 • ATK x1.5 • HP x1.5", cx, height - 83f, 8f, 0xFFFFE88A.toInt(), false, true)
            actionButton(c, width * .08f, height - 104f, width * .43f, height - 66f, "BUY PACK")
            actionButton(c, width * .57f, height - 104f, width * .92f, height - 66f, "BUY BOX x3")
        } else {
            panel(c, cx - 112f, cy - 145f, cx + 112f, cy + 145f, 0xFF15152D.toInt(), 16f)
            p.color = revealColor; p.style = Paint.Style.STROKE; p.strokeWidth = 7f; c.drawRoundRect(cx - 105f, cy - 138f, cx + 105f, cy + 138f, 15f, 15f, p); p.style = Paint.Style.FILL
            p.color = 0x44FFFFFF; c.drawCircle(cx, cy - 35f, 58f, p)
            label(c, "✦", cx, cy - 12f, 66f, Color.WHITE, true, true)
            label(c, revealTitle, cx, cy + 58f, 13f, Color.WHITE, true, true)
            label(c, "TAP TO CONTINUE", cx, height - 78f, 14f, 0xFFFFE39A.toInt(), true, true)
        }
    }

    private fun drawHeroes(c: Canvas) {
        drawHeader(c, "HEROES & CURSOR TREE")
        label(c, "TITAN CURSOR SKILL BRANCH", width / 2f, 86f, 11f, 0xFFBCEBFF.toInt(), true, true)
        val cursorNames = listOf("DAMAGE", "RADIUS", "AUTO-SLASH", "RIP SPEED")
        val cursorLevels = listOf(state.cursorUpgrade.damageLevel, state.cursorUpgrade.radiusLevel, state.cursorUpgrade.autoSlashLevel, state.cursorUpgrade.packSpeedLevel)
        cursorNames.forEachIndexed { i, name ->
            val x = width * (.125f + i * .25f)
            panel(c, x - 43f, 96f, x + 43f, 147f, 0xDD211C3D.toInt(), 8f)
            label(c, name, x, 115f, 8f, Color.WHITE, true, true)
            label(c, "LV ${cursorLevels[i]}  +", x, 135f, 10f, 0xFFFFD78A.toInt(), true, true)
        }
        panel(c, width * .12f, 150f, width * .88f, 176f, 0xDD211C3D.toInt(), 7f)
        label(c, "CHAPTER 3 TREE • ACT 2 COMMON DEATH COINS: T${state.act2DeathCoinSkillTier}/3", width / 2f, 167f, 8f, 0xFFFFD88C.toInt(), true, true)
        label(c, if (state.act2DeathCoinSkillTier >= 3) "UNLOCKED: EACH ACT 2 COMMON HERO DEATH = +1 TEMP COIN" else "TAP TO UPGRADE • COST ${3 + state.act2DeathCoinSkillTier} TITAN CORES", width / 2f, 187f, 7f, Color.WHITE, false, true)
        val owned = state.heroes.filter { it.copies > 0 || it.active }.take(8)
        owned.forEachIndexed { i, h ->
            val col = i % 4; val row = i / 4
            val x = width * (.125f + col * .25f); val y = 198f + row * 45f
            panel(c, x - width * .115f, y, x + width * .115f, y + 48f, 0xD91B1A35.toInt(), 8f)
            p.color = h.color; c.drawCircle(x - 66f, y + 14f, 8f, p)
            label(c, h.name, x + 1f, y + 17f, 9f, Color.WHITE, true, true)
            label(c, "K ${h.kills} • T ${h.skillTier}/5 • x${h.copies}", x, y + 37f, 8f, RarityTier.fromName(h.bestRarity).color, true, true)
        }
        label(c, "ACCESSORIES (TAP TO EQUIP)", width / 2f, 310f, 9f, 0xFFFFD88C.toInt(), true, true)
        if (state.accessories.isEmpty()) label(c, "Find combat accessories in booster packs", width / 2f, 309f, 8f, Color.WHITE, false, true)
        state.accessories.take(4).forEachIndexed { i, accessory ->
            val x = width * (.125f + i * .25f)
            label(c, (if (accessory.equipped) "[ON] " else "[OFF] ") + accessory.name, x, 310f, 8f, if (accessory.equipped) 0xFF7CE6A4.toInt() else Color.WHITE, true, true)
        }
        label(c, "LUCK ARTIFACTS • TOTAL LUCK x${"%.2f".format(state.totalLuck())}", width / 2f, 329f, 9f, 0xFFFFD88C.toInt(), true, true)
        if (state.artifacts.isEmpty()) label(c, "Lucky Clover • Fate Dice • Astral Prism drop from packs", width / 2f, 346f, 8f, Color.WHITE, false, true)
        state.artifacts.take(4).forEachIndexed { i, a ->
            val x = width * (.125f + i * .25f)
            label(c, (if (a.equipped) "[ON] " else "[OFF] ") + a.name + " +${(a.luckPercent * 100).toInt()}%", x, 347f, 8f, if (a.equipped) 0xFF7CE6A4.toInt() else Color.WHITE, true, true)
        }
    }

    private fun drawTomes(c: Canvas) {
        drawHeader(c, "SPELL TOMES & QUESTS")
        TomeType.values().forEachIndexed { i, tome ->
            val x = width * .27f + (i % 2) * width * .46f
            val y = height * .27f + (i / 2) * height * .34f
            val quest = state.tomeQuests.find { it.tome == tome.name } ?: TomeQuest(tome.name)
            val rarity = state.tomeRarity(tome.name)
            panel(c, x - 145f, y - 48f, x + 145f, y + 80f, 0xD91C1938.toInt(), 12f)
            if (rarity == TomeRarity.TITANIC_ETHEREAL) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f
                p.shader = LinearGradient(x - 145f, y - 48f, x + 145f, y + 80f,
                    intArrayOf(0xFFFFD76A.toInt(), 0xFFFF72D2.toInt(), 0xFF79EFFF.toInt(), 0xFFB18CFF.toInt(), 0xFFFFD76A.toInt()), null, Shader.TileMode.MIRROR)
                c.drawRoundRect(x - 145f, y - 48f, x + 145f, y + 80f, 12f, 12f, p)
                p.shader = null; p.style = Paint.Style.FILL
            } else {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = rarity?.color ?: 0xFF756A9E.toInt()
                c.drawRoundRect(x - 145f, y - 48f, x + 145f, y + 80f, 12f, 12f, p); p.style = Paint.Style.FILL
            }
            label(c, tome.title, x, y - 20f, 17f, 0xFFBCEBFF.toInt(), true, true)
            label(c, "${rarity?.title ?: "STANDARD"} • DMG x${"%.2f".format(rarity?.damageMultiplier ?: 1f)} • AREA x${"%.2f".format(rarity?.radiusMultiplier ?: 1f)}", x, y - 2f, 8f, rarity?.color ?: Color.WHITE, true, true)
            label(c, "QUEST ${quest.triggers}/${quest.goal} • BASE ${tome.baseDurationSeconds.toInt()}s", x, y + 17f, 8f, 0xFFFFD88C.toInt(), true, true)
            label(c, "DUR ${quest.durationLevel}  AOE ${quest.radiusLevel}  DMG ${quest.damageLevel} / CAP ${state.tomeSkillCap()}", x, y + 34f, 8f, 0xFF7CE6A4.toInt(), true, true)
            val branchW = 88f
            listOf("DURATION", "AOE", "DAMAGE").forEachIndexed { branch, name ->
                actionButton(c, x - 135f + branch * 90f, y + 47f, x - 53f + branch * 90f, y + 74f, name)
            }
        }
        label(c, "Each branch is capped by your highest unlocked Pack tier. Complete the tome quest to unlock its tree.", width / 2f,
            height - 84f, 9f, 0xFFD7D8F2.toInt(), false, true)
    }

    private fun drawAscension(c: Canvas) {
        drawHeader(c, "TITAN CORE ASCENSION")
        label(c, "Spend Titan Cores to permanently strengthen future runs.", width / 2f, 100f, 13f, Color.WHITE, false, true)
        val upgrades = listOf(
            Triple("Tower HP", state.towerLevel, 2 + state.towerLevel),
            Triple("Global Hero Stats", (state.globalHeroBonus * 100).toInt(), 2 + (state.globalHeroBonus * 10).toInt()),
            Triple("Biome Luck", state.biomeLuckLevel, 2 + state.biomeLuckLevel),
            Triple("Starting Packs", state.startingPacksLevel, 2 + state.startingPacksLevel)
        )
        upgrades.forEachIndexed { i, item ->
            val x = width * .27f + (i % 2) * width * .46f
            val y = height * .31f + (i / 2) * height * .3f
            panel(c, x - 145f, y - 35f, x + 145f, y + 58f, 0xDD201C3D.toInt(), 12f)
            label(c, item.first, x, y - 5f, 16f, Color.WHITE, true, true)
            label(c, "LEVEL ${item.second} • COST ${item.third} CORES", x, y + 17f, 11f, 0xFFFFD78A.toInt(), false, true)
            actionButton(c, x - 58f, y + 27f, x + 58f, y + 53f, "ASCEND")
        }
        panel(c, 14f, height - 135f, width - 14f, height - 82f, 0xDD201C3D.toInt(), 10f)
        label(c, "COMBAT CURSOR SKILLS • CORES ${state.titanCores}", width / 2f, height - 116f, 10f, 0xFFBCEBFF.toInt(), true, true)
        val cursorLabels = listOf("DMG LV ${state.cursorUpgrade.damageLevel}", "RADIUS LV ${state.cursorUpgrade.radiusLevel}", "AUTO LV ${state.cursorUpgrade.autoSlashLevel}")
        cursorLabels.forEachIndexed { i, text ->
            val left = width * .08f + i * width * .31f
            actionButton(c, left, height - 108f, left + width * .25f, height - 87f, text)
        }
        label(c, "Titan Cores: ${state.titanCores}", width / 2f, height - 65f, 12f, 0xFFFFA6F4.toInt(), true, true)
    }

    private fun drawQuestsAndCollection(c: Canvas) {
        drawHeader(c, "QUESTS & COLLECTION BOOK")
        label(c, "CHAPTER $collectionChapterPage • ${Biome.values()[(collectionChapterPage - 1) % Biome.values().size].title.uppercase()}", width / 2f, 91f, 12f, 0xFFBCEBFF.toInt(), true, true)
        actionButton(c, 18f, 72f, 82f, 105f, "< CH")
        actionButton(c, width - 82f, 72f, width - 18f, 105f, "CH >")
        label(c, "PERMANENT COIN-MULTIPLIER QUESTS", width / 2f, 122f, 10f, 0xFFFFD88C.toInt(), true, true)
        state.quests.forEachIndexed { i, q ->
            val y = 143f + i * 16f
            label(c, "${q.title} ${q.progress.coerceAtMost(q.goal)}/${q.goal} (+${(q.coinMultiplierReward * 100).toInt()}%)", 22f, y, 8f, Color.WHITE)
            if (!q.claimed && q.progress >= q.goal) actionButton(c, width - 104f, y - 13f, width - 18f, y + 3f, "CLAIM")
            else label(c, if (q.claimed) "CLAIMED" else "IN PROGRESS", width - 18f, y, 7f, 0xFFB8C5E8.toInt(), true, true)
        }
        label(c, "HERO VARIANT COLLECTION • ${HeroCatalog.forChapter(collectionChapterPage).size} HEROES", width / 2f, 216f, 10f, 0xFFBCEBFF.toInt(), true, true)
        val chapterHeroes = HeroCatalog.forChapter(collectionChapterPage)
        chapterHeroes.forEachIndexed { i, def ->
            val col = i % 4; val row = i / 4
            val x = width * (.125f + col * .25f); val y = 244f + row * 49f
            panel(c, x - width * .115f, y - 17f, x + width * .115f, y + 25f, 0xD91C1938.toInt(), 7f)
            p.color = def.color; c.drawCircle(x - 66f, y - 4f, 7f, p)
            label(c, def.name, x + 1f, y - 1f, 8f, Color.WHITE, true, true)
            val tiers = RarityTier.values().count { state.hasDiscovered(def.id, it) }
            label(c, "$tiers/${RarityTier.values().size} TIERS", x, y + 13f, 7f, 0xFFFFD78A.toInt(), true, true)
            val maxPower = RarityTier.values().filter { state.hasDiscovered(def.id, it) }.maxOfOrNull { it.statMultiplier } ?: 1f
            label(c, "x$maxPower POWER", x, y + 24f, 6f, 0xFFC9C9E8.toInt(), false, true)
        }
        val discovered = chapterHeroes.sumOf { d -> RarityTier.values().count { state.hasDiscovered(d.id, it) } }
        val total = chapterHeroes.size * RarityTier.values().size
        label(c, "CHAPTER VARIANTS: $discovered/$total • ALL COLLECTIONS: ${state.collection.size} • FIRST DISCOVERIES: 50–200 GEMS", width / 2f, height - 60f, 8f, 0xFFFFD88C.toInt(), true, true)
    }

    private fun drawSettings(c: Canvas) {
        drawHeader(c, "SETTINGS & SAVE")
        label(c, "BoosterPackTitan_Save.json", width / 2f, height * .29f, 19f, Color.WHITE, true, true)
        label(c, saves.saveFile.absolutePath, width / 2f, height * .37f, 10f, 0xFFBFC1DD.toInt(), false, true)
        actionButton(c, width * .27f, height * .46f, width * .48f, height * .57f, "EXPORT JSON")
        actionButton(c, width * .52f, height * .46f, width * .73f, height * .57f, "IMPORT JSON")
        label(c, "Uses Android's document picker. Choose Downloads to store a backup.", width / 2f,
            height * .66f, 12f, 0xFFD7D8F2.toInt(), false, true)
        label(c, "Coin multiplier: x${"%.2f".format(state.coinMultiplier)} • Luck: x${"%.2f".format(state.luck)}",
            width / 2f, height * .74f, 13f, 0xFFFFD88C.toInt(), true, true)
    }

    private fun drawNavigation(c: Canvas) {
        val labels = listOf("TOWER", "PACKS", "HEROES", "TOMES", "ASCEND", "QUESTS", "SAVE")
        val itemW = width / labels.size.toFloat()
        labels.forEachIndexed { i, title ->
            val left = i * itemW + 2f
            val top = height - 48f
            panel(c, left, top, (i + 1) * itemW - 2f, height - 3f,
                if (activeTab == i) 0xFF6746B5.toInt() else 0xE817172E.toInt(), 8f)
            label(c, title, left + itemW / 2f, height - 19f, 10f, Color.WHITE, true, true)
        }
    }

    private fun openPack() {
        val pack = selectedPack()
        if (!state.unlocks(pack)) { announce("AREA ${pack.unlockChapter} REQUIRED"); return }
        if (!state.consumeFreePack(pack)) {
            if (state.coins >= pack.cost) state.coins -= pack.cost
            else { announce("NEED ${pack.cost} COINS • CAP ${state.effectiveCoinCap}"); return }
        }
        val cursedPack = state.cursedCursorActive
        state.registerPackOpened()
        state.quests.find { it.id == "open_20" }?.let { it.progress = min(it.goal, it.progress + 1) }
        val totalLuck = state.totalLuck()
        val rarity = RarityTier.roll(totalLuck, rng, pack.maxRarity)
        val pool = state.packPool(pack)
        val definition = if (pack == PackType.BASIC && state.heroes.firstOrNull { it.id == "kael_vanguard" }?.copies == 0) HeroCatalog.byId("kael_vanguard")!! else pool.random(rng)
        val shiny = ShinyModifier.roll(rng)
        val hero = state.heroes.firstOrNull { it.id == definition.id } ?: Hero.fromDefinition(definition).also { state.heroes.add(it) }
        if (cursedPack) {
            val sacrificed = state.resolveCursedPack(maxOf(1, hero.copies))
            revealTitle = "CURSED CURSOR!\\n${definition.name} WAS SACRIFICED\\n+$sacrificed SKULLS"
            revealColor = 0xFF9B75FF.toInt()
            reveal = true; packSwipe = 0f; screenShake = 14f; screenFlash = 1f
            particles.add(Particle(width * .5f, height * .4f, 0xFF9B75FF.toInt(), "cursed"))
            rebuildFieldHeroes()
            saves.save(state)
            announce("CURSED PACK — ${definition.name.uppercase()} SACRIFICED")
            return
        }
        hero.active = true
        hero.element = definition.element; hero.role = definition.role; hero.foilBonus = definition.foilBonusDescription()
        if (RarityTier.fromName(hero.bestRarity).ordinal < rarity.ordinal) hero.bestRarity = rarity.name
        val copies = when (rarity) {
            RarityTier.COMMON -> 1; RarityTier.FOIL -> 2; RarityTier.FULL_ART -> 3
            RarityTier.MYTHICAL -> 4; RarityTier.ULTRA -> 5; RarityTier.SECRET -> 6
        }
        hero.copies += copies
        if (shiny) hero.shinyCopies = (hero.shinyCopies + copies).coerceAtMost(hero.copies)
        hero.rarityCopies[rarity.name] = (hero.rarityCopies[rarity.name] ?: 0) + copies
        val foil = if (rarity == RarityTier.FOIL) definition.foilStats() else FoilStats()
        repeat(copies) {
            fieldHeroes.add(FieldHero(hero.id, hero.name, hero.color,
                hero.maxHp * rarity.statMultiplier * foil.hpMultiplier * if (shiny) ShinyModifier().hpMultiplier else 1f,
                hero.baseDamage * rarity.statMultiplier * foil.damageMultiplier * (1f + state.globalHeroBonus + state.accessoryAttack()) * if (shiny) ShinyModifier().attackMultiplier else 1f,
                hero.attackSpeed * foil.attackSpeedMultiplier, hero.attackRange * foil.rangeMultiplier, hero.critDamage + state.accessoryCrit(), hero.bashChance, hero.stunDuration, rarity, definition.element, definition.role,
                critChance = (.12f + foil.critChanceBonus).coerceAtMost(.75f), damageReduction = foil.damageReductionBonus,
                shiny = shiny))
        }
        val key = state.collectionKey(definition.id, rarity)
        state.collection[key] = (state.collection[key] ?: 0) + 1
        if (state.collectionRewardsClaimed.add(key)) {
            state.rainbowGems += rarity.gemReward
            revealTitle = "+${rarity.gemReward} GEMS!\n"
        } else revealTitle = ""
        revealTitle += "${if (shiny) "SHINY ✦ " else ""}${hero.name} x$copies\n${definition.role.title} • ${definition.element.title}\n${rarity.title.uppercase()} • HP x${rarity.statMultiplier} / DMG x${rarity.statMultiplier}${if (shiny) "\nSHINY ATK/HP x1.5" else ""}\nFOIL BONUS: ${definition.foilBonusDescription()}"
        revealColor = rarity.color
        val artifactDrops = listOf(
            LuckArtifact("lucky_clover", "Lucky Clover", .10f, "+10% pack luck"),
            LuckArtifact("fate_dice", "Fate Dice", .15f, "+15% pack luck"),
            LuckArtifact("astral_prism", "Astral Prism", .25f, "+25% pack luck")
        )
        val missingArtifacts = artifactDrops.filter { a -> state.artifacts.none { it.id == a.id } }
        if (missingArtifacts.isNotEmpty() && rng.nextFloat() < (.035f * totalLuck).coerceAtMost(.45f)) {
            val artifact = missingArtifacts.random(rng); state.artifacts.add(artifact); revealTitle += "\nARTIFACT: ${artifact.name}"
        }
        if (rng.nextFloat() < (.10f + rarity.ordinal * .035f + state.biomeLuckLevel * .015f).coerceAtMost(.65f)) {
            val tome = TomeType.values().random(rng)
            state.unlockedTomes.add(tome.name); state.equippedTomes.add(tome.name)
            val rolledTomeRarity = TomeRarity.roll(totalLuck, rng)
            val currentTomeRarity = state.tomeRarity(tome.name)
            if (rolledTomeRarity != null && (currentTomeRarity == null || rolledTomeRarity.ordinal > currentTomeRarity.ordinal)) {
                state.tomeRarities[tome.name] = rolledTomeRarity.name
                revealTitle += "\n${rolledTomeRarity.title.uppercase()} TOME: ${tome.title}"
            } else {
                if (!state.tomeRarities.containsKey(tome.name)) state.tomeRarities[tome.name] = "STANDARD"
                revealTitle += "\nTOME: ${tome.title} (${currentTomeRarity?.title ?: "STANDARD"})"
            }
        }
        if (rng.nextFloat() < (.055f * totalLuck).coerceAtMost(.5f)) {
            val accessories = listOf(Accessory("ember_ring_${state.packsOpened}", "Ember Ring", .08f, .02f, .02f), Accessory("prism_charm_${state.packsOpened}", "Prism Charm", .03f, .10f, .03f), Accessory("chrono_pin_${state.packsOpened}", "Chrono Pin", .02f, .03f, .10f))
            state.accessories.add(accessories.random(rng)); revealTitle += "\nACCESSORY FOUND"
        }
        reveal = true; packSwipe = 0f; screenShake = 8f; screenFlash = .8f
        rebuildFieldHeroes(); saves.save(state)
    }

    private fun cursorSlash(x: Float, y: Float) {
        if (state.runEnded || activeTab != 0) return
        cursorX = x; cursorY = y; cursorVisible = true
        val radius = state.cursorUpgrade.radius
        var hitCount = 0
        enemies.filter { hypot(it.x - x, it.y - y) <= radius }.forEach { enemy ->
            enemy.hp -= state.cursorUpgrade.damage
            enemy.stun = max(enemy.stun, .12f + state.cursorUpgrade.damageLevel * .015f)
            particles.add(Particle(enemy.x, enemy.y, 0xFF8DEBFF.toInt(), "cursor-slash")); hitCount++
        }
        if (hitCount > 0) { screenFlash = max(screenFlash, .08f); announce("TITAN CURSOR: $hitCount HIT${if (hitCount == 1) "" else "S"}") }
    }

    private fun autoCursorSlash() {
        if (enemies.isEmpty() || state.runEnded) return
        val target = enemies.minByOrNull { it.x } ?: return
        cursorSlash(target.x, target.y)
    }

    private fun handleTap(x: Float, y: Float) {
        if (activeTab == 0 && state.chapter <= 3 && y in 112f..143f) {
            if (state.purchaseTowerHpUpgrade()) announce("TOWER MAX HP +100% • ${state.towerMaxHp.toInt()} MAX HP")
            else announce("NO TOWER HP UPGRADE OPTIONS")
            return
        }
        if (activeTab == 0 && state.chapter > 3 && y in 218f..246f) {
            if (state.purchaseTowerHpUpgrade()) announce("TOWER MAX HP +100% • ${state.towerMaxHp.toInt()} MAX HP")
            else announce("NO TOWER HP UPGRADE OPTIONS")
            return
        }
        if (activeTab == 0 && state.chapter > 3 && y in 184f..216f) {
            if (state.enterAct2()) {
                riftMode = false
                enemies.clear()
                bossSpawnedThisChapter = false
                state.enterNewAreaOrRift()
                repeat(4) { spawnEnemy() }
                announce(if (state.isAct2HardGateActive()) "ACT 2 ENTERED — NATURE RIFT HARD GATE ACTIVE!" else "ACT 2 ENTERED")
            } else announce("DEFEAT THE LICH KING FIRST")
            return
        }
        if (activeTab == 0 && state.chapter > 3 && y in 145f..181f) {
            if (!state.act1LichKingDefeated) { announce("DEFEAT THE LICH KING FIRST"); return }
            val idx = (x / (width / 4f)).toInt().coerceIn(0, 3)
            val targetChapter = idx + 1
            if (state.canEnterAct2Chapter(targetChapter)) {
                if (state.enterAct2Chapter(targetChapter)) {
                    riftMode = false
                    enemies.clear()
                    bossSpawnedThisChapter = false
                    state.enterNewAreaOrRift()
                    repeat(4) { spawnEnemy() }
                    announce("ACT 2 • CHAPTER $targetChapter ENTERED")
                }
            } else announce("CLEAR ${listOf("NATURE", "DEATH", "EXOTIC", "LIFE")[idx]} RIFT FIRST")
            return
        }
        if (activeTab == 0 && state.chapter > 3 && y in 96f..142f) {
            val index = (x / (width / 4f)).toInt().coerceIn(0, 3)
            selectedRift = RiftType.values()[index]
            riftMode = true
            state.enterNewAreaOrRift()
            rebuildFieldHeroes()
            bossSpawnedThisChapter = false
            enemies.clear()
            repeat(3) { spawnEnemy() }
            announce("${selectedRift.title.uppercase()} ENTERED • ${selectedRift.element.title.uppercase()} AFFINITY")
            return
        }
        if (y > height - 54f) {
            activeTab = (x / (width / 7f)).toInt().coerceIn(0, 6)
            return
        }
        when (activeTab) {
            0 -> if (!state.runEnded && x > width * .70f && x < width * .95f && y in (height * .20f)..(height * .42f)) {
                val cost = 2L + state.packGeneratorLevel * 2L
                if (state.packGeneratorLevel >= 5) announce("PACK GENERATOR MAX LEVEL")
                else if (state.coins >= cost) {
                    state.coins -= cost
                    state.packGeneratorLevel++
                    state.packGeneratorProgress = 0f
                    announce("PACK GENERATOR LV ${state.packGeneratorLevel} • ${state.packGeneratorInterval.toInt()}s")
                } else announce("GENERATOR UPGRADE NEEDS $cost COINS")
            } else if (state.runEnded && y in (height * .52f)..(height * .72f)) {
                state.runEnded = false
                state.activeRunTemporaryCoins = state.nextRunTemporaryCoins
                state.coins = (state.coins + state.nextRunTemporaryCoins).coerceAtMost(state.coinCap + state.activeRunTemporaryCoins)
                state.nextRunTemporaryCoins = 0L
                state.deathCoinsThisRun = 0L
                state.towerMaxHp += 100f
                state.towerHp = state.towerMaxHp
                state.towerLevel++
                enemies.clear()
                activeTomeEffects.clear()
                rebuildFieldHeroes()
                bossSpawnedThisChapter = false
                repeat(4) { spawnEnemy() }
                announce("TOWER REPAIRED — NEW RUN")
            }
            1 -> {
                if (reveal) reveal = false
                else if (y in 68f..116f) {
                    val index = (x / (width / 4f)).toInt().coerceIn(0, PackType.values().lastIndex)
                    val chosen = PackType.values()[index]
                    if (state.unlocks(chosen)) { state.selectedPack = chosen.name; announce("${selectedPack().title} SELECTED") }
                    else announce("AREA ${chosen.unlockChapter} REQUIRED")
                } else if (y > height - 110f && y < height - 54f && x < width * .5f) {
                    openPack()
                } else if (y > height - 110f && y < height - 54f && x >= width * .5f) {
                    if (!state.unlocks(selectedPack())) announce("AREA ${selectedPack().unlockChapter} REQUIRED")
                    else if (state.coins >= selectedPack().boosterBoxCost) {
                        state.coins -= selectedPack().boosterBoxCost
                        state.addFreePack(selectedPack(), 3)
                        state.boosterBoxes++
                        announce("${selectedPack().title} BOX OPENED • 3 PACKS ADDED")
                    } else announce("BOOSTER BOX NEEDS 5 COINS")
                }
            }
            2 -> {
                if (y in 150f..190f && x in (width * .12f)..(width * .88f)) {
                    if (state.chapter < 3) announce("REACH CHAPTER 3 TO UNLOCK THIS TREE")
                    else if (state.act2DeathCoinSkillTier >= 3) announce("ACT 2 DEATH-COIN SKILL MAXED")
                    else {
                        val cost = 3 + state.act2DeathCoinSkillTier
                        if (state.titanCores >= cost) {
                            state.titanCores -= cost
                            state.act2DeathCoinSkillTier++
                            state.act2DeathCoinSkill = state.act2DeathCoinSkillTier >= 3
                            announce("ACT 2 DEATH-COIN TREE TIER ${state.act2DeathCoinSkillTier}/3")
                        } else announce("NEED $cost TITAN CORES")
                    }
                } else if (y in 200f..244f && riftMode && selectedRift == RiftType.DEATH) {
                    if (state.upgradeSkeleton()) announce("SKELETON UPGRADED • LV ${state.skeletonUpgradeLevel}")
                    else announce("NEED ${10L * (state.skeletonUpgradeLevel + 1)} SKULLS")
                } else if (y in 200f..244f && riftMode && selectedRift == RiftType.NATURE) {
                    val target = if (x < width * .5f) "nature_trex" else "nature_amazon"
                    if (state.upgradeNatureSkill(target)) {
                        rebuildFieldHeroes()
                        announce("${if (target == "nature_trex") "T-REX" else "AMAZON"} SKILL TREE UPGRADED")
                    } else announce("NATURE SKILL NEEDS APPLES")
                } else if (y in 92f..147f) {
                    val index = ((x / width) * 4f).toInt().coerceIn(0, 3)
                    val cursor = state.cursorUpgrade
                    val level = when (index) { 0 -> cursor.damageLevel; 1 -> cursor.radiusLevel; 2 -> cursor.autoSlashLevel; else -> cursor.packSpeedLevel }
                    val cost = 250L * (level + 1)
                    if (state.coins >= cost) {
                        state.coins -= cost
                        when (index) { 0 -> cursor.damageLevel++; 1 -> cursor.radiusLevel++; 2 -> cursor.autoSlashLevel++; else -> cursor.packSpeedLevel++ }
                        announce("CURSOR ${listOf("DAMAGE", "RADIUS", "AUTO-SLASH", "RIP SPEED")[index]} UPGRADED")
                    } else announce("NEED $cost COINS")
                } else if (y in 282f..304f && state.accessories.isNotEmpty()) {
                    val index = ((x / width) * state.accessories.size).toInt().coerceIn(0, state.accessories.size - 1)
                    val item = state.accessories[index]; item.equipped = !item.equipped
                    rebuildFieldHeroes()
                    announce(if (item.equipped) "${item.name} EQUIPPED" else "${item.name} UNEQUIPPED")
                } else if (y in 322f..350f && state.artifacts.isNotEmpty()) {
                    val index = ((x / width) * state.artifacts.size).toInt().coerceIn(0, state.artifacts.size - 1)
                    val artifact = state.artifacts[index]; artifact.equipped = !artifact.equipped
                    announce(if (artifact.equipped) "${artifact.name} EQUIPPED" else "${artifact.name} UNEQUIPPED")
                }
            }
            3 -> handleTomeTap(x, y)
            4 -> handleAscensionTap(x, y)
            5 -> {
                if (y in 72f..110f && x < width * .25f) collectionChapterPage = (collectionChapterPage - 1).coerceAtLeast(1)
                else if (y in 72f..110f && x > width * .75f) collectionChapterPage = (collectionChapterPage + 1).coerceAtMost(min(5, state.chapter))
                else handleQuestTap(x, y)
            }
            6 -> {
                if (y in (height * .43f)..(height * .62f)) {
                    if (x < width / 2f) activity.exportSave() else activity.importSave()
                }
            }
        }
    }

    private fun handleTomeTap(x: Float, y: Float) {
        TomeType.values().forEachIndexed { i, tome ->
            val cx = width * .27f + (i % 2) * width * .46f
            val cy = height * .27f + (i / 2) * height * .34f
            if (x in (cx - 145f)..(cx + 145f) && y in (cy + 45f)..(cy + 90f)) {
                val quest = state.tomeQuests.find { it.tome == tome.name } ?: return@forEachIndexed
                if (!state.unlockedTomes.contains(tome.name)) {
                    val cost = tome.upgradeCost(0)
                    if (state.coins >= cost) {
                        state.coins -= cost; state.unlockedTomes.add(tome.name); state.equippedTomes.add(tome.name)
                        if (!state.tomeRarities.containsKey(tome.name)) state.tomeRarities[tome.name] = "STANDARD"
                        announce("${tome.title} SKILL TREE UNLOCKED")
                    } else announce("NEED $cost COINS")
                    return@forEachIndexed
                }
                if (!quest.claimed) {
                    if (quest.triggers >= quest.goal) { quest.claimed = true; announce("${tome.title} QUEST COMPLETE — TREE UNLOCKED") }
                    else { announce("QUEST LOCKED: ${quest.triggers}/${quest.goal}"); return@forEachIndexed }
                }
                val branch = when {
                    x < cx - 45f -> TomeSkillBranch.DURATION
                    x < cx + 45f -> TomeSkillBranch.AOE_RADIUS
                    else -> TomeSkillBranch.DAMAGE
                }
                val level = when (branch) { TomeSkillBranch.DURATION -> quest.durationLevel; TomeSkillBranch.AOE_RADIUS -> quest.radiusLevel; TomeSkillBranch.DAMAGE -> quest.damageLevel }
                val cap = state.tomeSkillCap()
                if (level >= cap) { announce("${branch.name} BRANCH MAXED FOR CURRENT PACK TIER"); return@forEachIndexed }
                val cost = 125L + level * 175L + when (branch) { TomeSkillBranch.DURATION -> 0L; TomeSkillBranch.AOE_RADIUS -> 50L; TomeSkillBranch.DAMAGE -> 100L }
                if (state.coins >= cost) {
                    state.coins -= cost
                    when (branch) { TomeSkillBranch.DURATION -> quest.durationLevel++; TomeSkillBranch.AOE_RADIUS -> quest.radiusLevel++; TomeSkillBranch.DAMAGE -> quest.damageLevel++ }
                    announce("${tome.title} ${branch.name} LV ${level + 1}")
                } else announce("NEED $cost COINS")
            }
        }
    }

    private fun handleAscensionTap(x: Float, y: Float) {
        if (y in (height - 112f)..(height - 82f)) {
            val branch = when {
                x < width * .38f -> "damage"
                x < width * .69f -> "radius"
                else -> "auto"
            }
            val level = when (branch) { "damage" -> state.cursorUpgrade.damageLevel; "radius" -> state.cursorUpgrade.radiusLevel; else -> state.cursorUpgrade.autoSlashLevel }
            val cost = 2 + level * 2
            if (state.titanCores < cost) announce("NEED $cost TITAN CORES") else {
                state.titanCores -= cost
                when (branch) { "damage" -> state.cursorUpgrade.damageLevel++; "radius" -> state.cursorUpgrade.radiusLevel++; else -> state.cursorUpgrade.autoSlashLevel++ }
                announce("CURSOR ${branch.uppercase()} UPGRADED")
            }
            return
        }
        val entries = listOf("tower", "global", "luck", "packs")
        entries.forEachIndexed { i, key ->
            val cx = width * .27f + (i % 2) * width * .46f
            val cy = height * .31f + (i / 2) * height * .3f
            if (x in (cx - 145f)..(cx + 145f) && y in (cy + 20f)..(cy + 65f)) {
                val cost = when (key) {
                    "tower" -> 2 + state.towerLevel
                    "global" -> 2 + (state.globalHeroBonus * 10f).toInt()
                    "luck" -> 2 + state.biomeLuckLevel
                    else -> 2 + state.startingPacksLevel
                }
                if (state.titanCores < cost) { announce("NOT ENOUGH TITAN CORES"); return@forEachIndexed }
                state.titanCores -= cost
                when (key) {
                    "tower" -> { state.towerLevel++; state.towerMaxHp += 250f; state.towerHp += 250f }
                    "global" -> state.globalHeroBonus += .05f
                    "luck" -> { state.biomeLuckLevel++; state.luck += .08f }
                    "packs" -> { state.startingPacksLevel++; state.freePacks++ }
                }
                rebuildFieldHeroes()
                announce("${key.uppercase()} ASCENSION UPGRADED")
            }
        }
    }

    private fun handleQuestTap(x: Float, y: Float) {
        state.quests.forEachIndexed { i, q ->
            val rowY = 143f + i * 16f
            if (x > width - 150f && y in (rowY - 13f)..(rowY + 3f)) {
                if (!q.claimed && q.progress >= q.goal) {
                    q.claimed = true
                    state.coinMultiplier += q.coinMultiplierReward
                    state.coinCap++
                    announce("QUEST CLAIMED • COIN CAP +1 = ${state.coinCap}")
                }
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                touchX = event.x; touchY = event.y; dragX = event.x; dragY = event.y
                if (activeTab == 1 && !reveal && event.y > height * .25f && event.y < height * .83f) packSwipe = .04f
                if (activeTab == 0 && event.y < height - 80f && event.y > 100f) { cursorX = event.x; cursorY = event.y; cursorVisible = true }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (activeTab == 0) cursorSlash(event.x, event.y)
                if (activeTab == 1 && !reveal) {
                    val delta = abs(event.x - dragX) + abs(event.y - dragY)
                    packSwipe = (packSwipe + delta / width * 1.4f * state.cursorUpgrade.packSpeed).coerceAtMost(1f)
                    dragX = event.x; dragY = event.y
                    if (packSwipe >= .72f) openPack()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val dx = abs(event.x - touchX) + abs(event.y - touchY)
                if (activeTab == 0 && state.chapter > 3 && event.y in 96f..142f && dx < 18f) handleTap(event.x, event.y)
                else if (activeTab == 0 && !state.runEnded && event.y < height - 80f) cursorSlash(event.x, event.y)
                else if (dx < 18f) handleTap(event.x, event.y)
                else if (activeTab == 1 && !reveal && packSwipe >= .35f) openPack()
                return true
            }
        }
        return true
    }

    private fun panel(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int, radius: Float = 12f) {
        p.shader = null; p.style = Paint.Style.FILL; p.color = color
        c.drawRoundRect(l, t, r, b, radius, radius, p)
    }

    private fun actionButton(c: Canvas, l: Float, t: Float, r: Float, b: Float, text: String) {
        panel(c, l, t, r, b, 0xFF6748B8.toInt(), 9f)
        label(c, text, (l + r) / 2f, (t + b) / 2f + 4f, 11f, Color.WHITE, true, true)
    }

    private fun label(c: Canvas, text: String, x: Float, y: Float, size: Float,
                      color: Int, bold: Boolean = false, center: Boolean = false) {
        p.shader = null; p.style = Paint.Style.FILL; p.color = color; p.textSize = size
        p.typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        p.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
        val lines = text.split("\n")
        lines.forEachIndexed { i, line -> c.drawText(line, x, y + i * (size + 4f), p) }
    }

    private fun bar(c: Canvas, x: Float, y: Float, w: Float, h: Float, ratio: Float, color: Int) {
        panel(c, x, y, x + w, y + h, 0xFF30213D.toInt(), h / 2f)
        panel(c, x, y, x + w * ratio.coerceIn(0f, 1f), y + h, color, h / 2f)
    }

    private fun drawParticles(c: Canvas) {
        particles.forEach { particle ->
            val alpha = (255f * (particle.life / particle.maxLife).coerceIn(0f, 1f)).toInt()
            p.color = (particle.color and 0x00FFFFFF) or (alpha shl 24)
            val radius = if (particle.kind.contains("meteor") || particle.kind.contains("thunder")) 5f + (1f - particle.life / particle.maxLife) * 12f else 3f + particle.life * 4f
            if (particle.kind.contains("thunder")) {
                p.strokeWidth = 3f; p.style = Paint.Style.STROKE
                c.drawLine(particle.x, particle.y - radius * 3f, particle.x + sin(elapsed * 30f) * 8f, particle.y + radius * 2f, p)
                p.style = Paint.Style.FILL
            } else c.drawCircle(particle.x, particle.y, radius, p)
        }
    }

    private fun announce(text: String) { toastText = text; toastTime = 2.4f }

    private data class EnemyArchetype(val name: String, val color: Int, val element: Element, val hpScale: Float, val damageScale: Float)



    private data class Enemy(
        var x: Float, var y: Float, var hp: Float, val maxHp: Float,
        var damage: Float, var speed: Float, val boss: Boolean,
        val name: String, var color: Int, var stun: Float = 0f, var bob: Float = 0f,
        val element: Element = Element.NATURE, var heroAttackCooldown: Float = 0f,
        var phase: Int = 1, var darkAura: Boolean = false,
        var bleedPerSecond: Float = 0f, var bleedRemaining: Float = 0f
    )
    private data class FieldHero(
        val id: String, val name: String, val color: Int, val hp: Float, val damage: Float,
        val attackSpeed: Float, val range: Float, val crit: Float, val bashChance: Float,
        val stunDuration: Float, val rarity: RarityTier = RarityTier.COMMON,
        val element: Element = Element.NATURE, val role: HeroRole = HeroRole.FIGHTER,
        var cooldown: Float = .25f, var bob: Float = 0f, val critChance: Float = .12f, val damageReduction: Float = 0f,
        val shiny: Boolean = false, var currentHp: Float = hp,
        var specialCooldown: Float = when (id) { "nature_trex" -> 8f; "nature_amazon" -> 2f; "nature_ranger" -> 10f; else -> 999999f }
    )
    private data class TomeEffect(
        val x: Float, val y: Float, val radius: Float, var remaining: Float, val duration: Float,
        val color: Int, val screenWide: Boolean
    )
    private data class DamagePopup(var x: Float, var y: Float, val text: String, val color: Int, var life: Float = .9f)
    private data class Particle(
        var x: Float, var y: Float, val color: Int, val kind: String,
        var life: Float = .55f, val maxLife: Float = .55f,
        var vx: Float = Random.Default.nextFloat() * 80f - 40f,
        var vy: Float = Random.Default.nextFloat() * -95f
    )
}
