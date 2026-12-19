# Training Dummy — Combat Telemetry Lab (NeoForge 1.21.1)

[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.1-62B47A?style=for-the-badge)](https://www.minecraft.net/)
[![Loader](https://img.shields.io/badge/Loader-NeoForge%2021.1+-EA580C?style=for-the-badge)](https://neoforged.net/)
[![Kotlin for Forge](https://img.shields.io/badge/Requires-Kotlin%20for%20Forge%205.3+-7F52FF?style=for-the-badge)](https://www.curseforge.com/minecraft/mc-mods/kotlin-for-forge)
[![Languages](https://img.shields.io/badge/Lang-EN%20%7C%20PT--BR-38BDF8?style=for-the-badge)](#localization)

A complete ground-up rewrite of **Training Dummy** for **Minecraft 1.21.1 (NeoForge)** — built as a clean, self-contained **combat testing & telemetry lab** with zero external UI/panel library dependencies. Test modded weapons, armor sets, Curios/Artifacts, enchantments, projectiles, shields, and DPS builds with pixel-crisp SDF glass UIs, 3D in-world panels, persistent rankings, and Redstone automation.

![Banner](images/01_hero_banner.png)

---

## Highlights

- **7 Dedicated Combat Modes:** `Simple`, `Advanced`, `Comparison`, `DPS`, `Tank`, `Projectile`, and `Accumulator`.
- **Modern Dark Glass UI (`Training Dummy Lab`):** Custom GLSL SDF-shader rounded geometry, smooth animations, 360° interactive 3D preview, drag-and-drop inventory equipping, and responsive scaling across GUI scales.
- **Full Gear, Real Shield Stance & Curios/Artifacts Support:** Equip armor, weapons, offhand shields (with real Minecraft/modded shield blocking), and optional **Curios/Artifacts** (functional ticks, attribute modifiers, cosmetic slots, and 3D rendering).
- **Entity Mimicry (`@mod` Bilingual Search):** Simulate any vanilla or modded entity (`Zombie`, `Spider`, `Warden`, `Player`, modded bosses) so enchantments like *Smite*, *Bane of Arthropods*, *Impaling*, and modded predicates trigger naturally.
- **3D In-World Panels, Side HUD & `Display Block`:** Unified rendering across on-screen HUD, 3D world panels (`Floating`, `Fixed Side`, or `Base Stand (Tilted)` with configurable tilt angle), and standalone `Display Block` holograms.
- **Visual & Theme Studio:** 6 built-in themes + custom resource-free theme packs (`config/trainingdummy/themes/<id>/`), bundled crisp TTF fonts, CSS-style borders/fills, HSV+Hex color picker, and customizable floating damage numbers.
- **Server-Side Rankings & Redstone Automation:** Persistent leaderboards (*Highest Hit*, *Highest DPS*, *Pure Armor Tank*) with admin commands, plus a `Dummy Management Block` supporting 8 Redstone trigger modes.
- **Multiplayer & Modpack Ready:** Event-driven HUD targeting (no server tick loops), environmental damage cooldowns (prevents cactus/fire/lava tick spam), hit deduplication (`xN`) for multi-hit/firearm mods, and full `en_us` / `pt_br` localization.

---

## Training Dummy Lab UI & Equipment

Right-click any Training Dummy to open the **`Training Dummy Lab`** 3-zone interface (optional toggle **`Menu Only via Base`** restricts opening to clicks on the `basePlate`—great for bow and firearm testing).

<!-- SCREENSHOT: 02_main_lab_menu.png -->
![Main Lab Menu](images/02_main_lab_menu.png)

### Equipment, Quick Swap & Safety Rules
- **Drag & Drop + Double-Click:** Drag any item from the embedded inventory grid directly onto any armor, mainhand, offhand, or Curio slot (strictly validated server-side to prevent item duplication).
- **Quick Swap (`Player ↔ Dummy`):**
  - **Left-Click (`Swap Gear`):** Swaps all 4 armor slots between you and the Dummy.
  - **Shift + Click (`Swap + Curios`):** Swaps armor **and** Curios/Artifacts.
  - **Curse of Binding Protection:** Cursed armor equipped on the **player** is never removed or swapped; cursed items on the **Dummy** can only be removed/swapped while the Dummy is in **Advanced** mode.
- **Collect Items / Collect Dummy:** Return all equipped items to your inventory, or pick up the entire Dummy as a 3D item preserving its gear, Curios, upgrade tier, mimicry, and theme.
- **Real Shield Stance (`Upgraded`):** Equip a shield in the offhand and enable **Shield Stance** to make the Dummy visibly raise its shield and block frontal melee hits and projectiles using real vanilla/modded shield mechanics (`LivingShieldBlockEvent`).
- **Active Effects & Custom Attributes:** Inspect active potion effects (hover for level, remaining duration, and source mod) and view only attributes that deviate from the baseline of the Dummy or mimicked entity.
- **Hit Cache Ring Buffer (Right Panel):** Keeps the 5–10 most recent hits in volatile RAM (never bloats NBT), automatically grouping identical consecutive hits with a floating `xN` badge (ideal for multi-tick weapons and firearms like TaCZ).

---

## Combat Modes (HUD, World Panel & Display Block)

All 7 modes share the exact same live rendering pipeline across the on-screen **Side HUD**, the **3D World Panel**, and linked **`Display Block`** boards.

<!-- SCREENSHOT: 03_combat_modes_hud.png -->
![Combat mode hud](images/03_combat_modes_hud.png)

| Mode | Tier | What It Measures |
| :--- | :--- | :--- |
| **Simple** | Base / Upgraded | Direct, clean **Final Damage** readout with critical indicator. |
| **Advanced** | Upgraded | Full build breakdown: **Base Damage (Raw)**, positive offensive bonuses (enchantments, attributes, effects, relics, critical multiplier), defensive mitigations (armor, protection, resistance, shield), **Final Damage**, and `DamageType`. |
| **Comparison** | Upgraded | Sliding 2-hit side-by-side comparison (**Current Hit** vs **Previous Hit**, or a `1.0` Unarmed baseline on Hit 1). Highlights the winner with a gold frame + centered crown and compares Final Damage, Base Damage, Enchantments, Attributes/Relics, and Critical status per row. |
| **DPS** | Upgraded | **Window DPS**, **Peak DPS**, **Average DPS**, **Total Hits / Damage**, **Active Time**, and **Idle Reset** countdown bar. |
| **Tank** | Upgraded | **Dummy Armor / Toughness / EPF**, **Raw Damage**, **Mitigated Damage** (value & %), **Damage Taken**, and **Survival** (hits required to deplete configurable Tank Max HP). |
| **Projectile** | Upgraded | **Projectile DMG**, exact **Distance** (blocks), **Impact Speed** (blocks/s or Hitscan/Instant), **Flight Time** (ms), and **Headshot / Critical** classification. |
| **Accumulator** | Upgraded | Continuously sums **Total Damage**, **Raw Damage**, **Mitigated Damage**, **Total Hits**, and **Highest Hit** across an indefinite session until cleared via **Clean** or **Reset Stats**. |

---

## Entity Mimicry & Modpack Compatibility

<!-- SCREENSHOT: 04_mimicry_and_curios.png -->
![Mimicry](images/04_mimicry.png)

- **Entity Mimicry (`Upgraded`):**
  - Search by **current client language**, **English (`en_us`)**, **registry ID**, or **`@modid`** filter (e.g., `@minecraft zom`) with full keyboard navigation (`Ctrl+A/C/V/X`, `Ctrl+Backspace`, `Tab`, `↑/↓` + `Enter`).
  - Toggle **`Living Only`** (`LivingEntity`, enabled by default) to filter out technical entities/projectiles.
  - Includes **Recent** picks, **Quick Shortcuts** (`Zombie`, `Spider`, `Warden`, `Player` rendered with your local skin), and a **crash-safe 3D preview** that automatically blacklists incompatible modded renderers for the session without crashing.
  - Backed by `EntityPredicateMixin` so vanilla enchantments (*Smite*, *Bane of Arthropods*, *Impaling*) and modded entity-type/tag predicates treat the Dummy as the mimicked mob.
- **Optional Curios & Artifacts Integration (Soft Dependency):**
  - Works out of the box if **Curios** (and **Artifacts** or any Curios-based mod) is installed—zero dependency or crash if absent.
  - Exposes a real `ICuriosItemHandler` capability on the Dummy, applies attribute modifiers, runs `curioTick` / `onEquip` / `onUnequip` inside safe guards, supports cosmetic slots + per-slot visibility toggles, and renders Curios in 3D on the Dummy.
- **Smart Combat Handling:**
  - **Zero i-frame lockout** for player, mob, projectile, and explosion hits (accurate DPS for rapid combos and firearm mods).
  - **10-tick (0.5s) environmental cooldown** for passive sources (`cactus`, `inFire`, `onFire`, `lava`, `hotFloor`, `inWall`, `cramming`, `drown`) so standing on magma or next to a cactus never floods DPS.
  - **Multiplayer-safe HUD targeting:** On hit impact only (no server tick loops), the on-screen HUD triggers for the attacker and nearby players (`<= 16` blocks) looking directly at that Dummy without wall occlusion, and auto-hides early when moving `> 5` blocks away.
  - **Secret Extreme-Damage Easter Egg:** Hitting a Dummy for extreme damage (`>= 100,000` / `Float.MAX_VALUE`) launches it spinning into the sky (if knockback is present) or disintegrates it into dust/smoke (without knockback), reassembling after 5 seconds.

---

## Visual & Theme Studio + 3D World Panels

<!-- SCREENSHOT: 05_visual_studio_themes.png -->
![Themas](images/05_visual_studio_themes.png)

<!-- SCREENSHOT: 06_world_panel_base_stand.png -->
![Panel Base](images/06_world_panel_base_stand.png)

- **6 Built-In Themes:** `Dark Glass` (default), `Cherry Grove`, `Sculk Echo`, `The End`, `Nether Crimson`, and `Scarecrow Harvest` (inspired by the Dummy's own oak, straw, and pumpkin palette).
- **Custom Theme Packs:** Drop folders into `config/trainingdummy/themes/<id>/` with a `theme.json` and an optional 9-slice `frame.png` border overlay, then click **`Reload Packs (themes/)`** live in-game.
- **Bundled Crisp Fonts:** `Default (Minecraft)`, `Clean Sans (Droid)`, `JetBrains Mono`, `Fira Code`, `Classic Serif`, and `Uniform (Compact)`—applied across menus, HUDs, 3D panels, and floating damage numbers.
- **CSS-Inspired Customization:**
  - **Borders:** `Solid`, `Fade`, `Gradient`, `Grad. + Fade`, `Rainbow`, `Rainbow + Fade`, `Animated Pulse`.
  - **Panel Fills:** `Solid`, `Linear Gradient` (configurable angle), `Fade`, `Rainbow`, plus optional `Scanlines / Grid`.
  - **Floating Damage Studio:** Live animated preview, 8 presets, `8-Way Outline` / `Soft Shadow` / `Neon Glow` / `None`, sub-pixel outline & badge widths, optional RPG **Background / Badge** (radius, border width, padding, border style), auto color by damage type or custom dual colors, and 4 animations (`Elastic Pop`, `Smooth Float`, `Gravity Arc`, `Direct Fade`).
- **World Panel Placement & Independent Timers:**
  - Choose between `On-Screen HUD`, `World Panels`, `HUD + World Panel`, or `Disabled`.
  - World Panel positions: `Floating (Camera)`, `Fixed Side`, or **`Base Stand (Tilted)`** resting flush on the `basePlate` edge with a configurable **`Base Stand Tilt`** slider (`10°–75°`, step `1°`, default `53°`) and default `0.65x` scale.
  - Independent **HUD Display Time** (`10s` default) and **World Panel Time** (`10s` default) + **`Always Visible (With Result)`** toggle for World Panels.
  - **Per-Dummy Themes + Personal Override:** Each Dummy saves its own theme on the server, while any player can toggle **`Personal Theme (Override Dummies)`** client-side to view all Dummies in their preferred style.

---

## Combat Rankings & Admin Commands

<!-- SCREENSHOT: 07_rankings_screen.png -->
![RANK](images/07_rankings_screen.png)

### Ranking Categories
- **Highest Hit:** Ranked by **Raw (Pre-Mitigation) Damage** against a **clean, unarmored Default Dummy** (with an optional toggle to inspect Mimicry hits).
- **Highest DPS:** Ranked by **Peak DPS** alongside Average DPS and total hit count, filterable by weapon tag and player name.
- **Pure Armor Tank:** Evaluates **strictly the 4 equipped armor slots** (ignoring potions, extra attributes, shields, and Curios) and calculates the **maximum single-hit damage** the armor set can absorb while leaving a standard 20 HP player alive at **1 HP**.

### Admin Commands *(OP Permission Level 2)*

| Command | Description |
| :--- | :--- |
| `/trainingdummy rank clear` | Clears all saved ranking records on the server. |
| `/trainingdummy rank remove <player>` | Removes all ranking entries belonging to `<player>` (supports autocomplete). |
| `/trainingdummy rank lock <true\|false\|toggle>` | Locks or unlocks new ranking submissions (displays an admin lock banner in the Rankings UI). |
| `/trainingdummy rank minDamage [<value>]` | Views or sets the minimum base damage required for a hit to enter Rankings (`0` disables the filter; e.g. `1.0` blocks bare hands/torches). |
| `/trainingdummy rank allowEntities [<true\|false>]` | Views or toggles whether non-player entities (mobs, pets, summons) are allowed to register ranking entries. |

---

## Display Block & Redstone Automation

<!-- SCREENSHOT: 08_display_and_redstone_blocks.png -->
![Block](images/08_display_and_redstone_blocks.png)
### `Dummy Management Block` Trigger Modes
- **`Damage 0-15`** — Linearly scales Redstone strength `1–15` between configured Min and Max hit damage.
- **`Damage >=`** — Emits full signal `15` when a hit meets or exceeds the Threshold.
- **`DPS 0-15`** — Scales Redstone strength `1–15` from active DPS across linked Dummies.
- **`DPS >=`** — Emits full signal `15` when active DPS exceeds the Threshold.
- **`Survived Hit`** / **`Lethal Hit`** — Triggers on Tank survival or lethal damage exceeding Tank Max HP.
- **`New Record`** — Pulses whenever a new Damage/DPS leader record is broken.
- **`Shield Blocked`** — Triggers whenever a linked Dummy blocks an attack with its shield.
- Supports both **Continuous** (with configurable inactivity reset) and **Pulse** (configurable tick duration) emission modes, plus a live `0–15` signal meter in the block's UI.

---

## Requirements & Installation

- **Minecraft:** `1.21.1`
- **NeoForge:** `21.1.x` (`[21,)`)
- **Required Dependency:** [**Kotlin for Forge**](https://www.curseforge.com/minecraft/mc-mods/kotlin-for-forge) (`5.3.0+`)
- **Optional Integrations:** Curios API (`1.21.1`), Artifacts, and any modded weapon/armor/entity packs.

---

## License

License: MIT License

---

### 🤖 Development Note
This project was designed and developed with **AI assistance**.