# Training Dummy — Combat Telemetry Lab (NeoForge 1.21.1)

**The ultimate combat testing & DPS laboratory for Minecraft 1.21.1 (NeoForge) — rewritten from scratch with zero external UI library dependencies.**

Test vanilla and modded weapons, firearms, armor sets, shields, enchantments, potion builds, and Curios/Artifacts with a sleek **Modern Dark Glass** interface, crisp 3D in-world panels, customizable floating damage numbers, persistent rankings, and Redstone automation.

> **Required Dependency:** [**Kotlin for Forge (5.3.0+)**](https://www.curseforge.com/minecraft/mc-mods/kotlin-for-forge)
> **Optional Compatibility:** Curios API, Artifacts, modded weapons/firearms (e.g. TaCZ), custom enchantments & bosses.
> **Languages Included:** English (`en_us`) & Portuguese (`pt_br`).

![Training Dummy Hero Banner](https://raw.githubusercontent.com/IanIury/Training-Dummy/1.21.1/images/01_hero_banner.png)

---

## Why Add Training Dummy to Your Modpack?

- **Built for Modded Combat:** No i-frame lockout for rapid combos or multi-hit firearms, full `DamageType` breakdown, and automatic cooldown on passive environmental ticks (cactus, fire, lava) so DPS stays clean.
- **Plug-and-Play Curios & Artifacts:** Soft integration automatically detects Curios if installed—full attribute modifiers, functional ticks, cosmetic slots, and 3D rendering on the Dummy without requiring Curios.
- **Multiplayer-Friendly Performance:** Event-driven HUD targeting only shows the on-screen HUD to the attacker and nearby observers looking directly at that Dummy (no server tick loops) and auto-hides when you walk `> 5` blocks away.
- **Zero Extra Panel Libraries:** Completely self-contained—does **not** require `WorldPanel` or any third-party UI library.

---

## Quick Start

1. Craft and place a **Training Dummy** (already supports armor, weapons, gear swap, and floating damage numbers!).
2. Right-click it with a **Dummy Upgrade Core** (or craft an **Upgraded Training Dummy** directly) to unlock all **7 Combat Modes**, **Entity Mimicry**, **Shield Stance**, **HUD & 3D World Panels**, and **Rankings**.
3. Right-click the Dummy to open the **`Training Dummy Lab`** menu.
4. Use a **Dummy Linker** to bind a Dummy (it glows client-side while you hold the Linker!) to a **Display Block** or **Dummy Management Block**.

![Training Dummy Lab — Main Menu](https://raw.githubusercontent.com/IanIury/Training-Dummy/1.21.1/images/02_main_lab_menu.png)

---

## 7 Combat Modes

Every mode renders identically across your **On-Screen Side HUD**, **3D World Panels**, and linked **`Display Block`** holograms:

- **Simple** *(Base & Upgraded)* — Clean final damage readout with critical badge.
- **Advanced** — Complete damage breakdown: Raw Base Damage, Enchantment/Attribute/Potion/Relic bonuses, Critical multiplier, Defensive Mitigations, Final Damage, and `DamageType`.
- **Comparison** — Automatic sliding 2-hit comparison (**Current Hit** vs **Previous Hit**, or `1.0` Unarmed baseline on Hit 1) with a winner crown and row-by-row stat highlights.
- **DPS** — Window DPS, Peak DPS, Average DPS, Total Hits, Active Combat Time, and Idle Reset progress bar.
- **Tank** — Dummy Armor/Toughness/EPF, Raw Incoming Damage, Mitigated Damage (`%`), Damage Taken, and Survival (hits needed to deplete your configured Tank Max HP).
- **Projectile** — Projectile damage, exact shot distance (blocks), impact speed (blocks/s or Hitscan), flight time (ms), and Headshot / Critical detection.
- **Accumulator** — Continuously sums all damage, raw damage, mitigated damage, hits, and highest hit indefinitely until you click **Clean** or **Reset Stats**.

![Combat Modes HUD Showcase](https://raw.githubusercontent.com/IanIury/Training-Dummy/1.21.1/images/03_combat_modes_hud.png)

---

## Gear, Real Shield Stance & Entity Mimicry

### Full Equipment & Curios Lab
- **Drag & Drop / Double-Click:** Equip armor, mainhand, offhand, and Curios directly from your inventory inside the menu.
- **Quick Swap (`Player ↔ Dummy`):** Click **`Swap Gear`** to swap armor, or **`Shift + Click`** to swap armor **and** Curios/Artifacts. Respects **Curse of Binding** safely (never strips cursed armor from players).
- **3D Portable Dummy Item:** Pick up any Dummy with **`Collect Dummy`**—the item renders in 3D in your hand wearing its gear! Right-click a placed Dummy while holding another Dummy item to quick-swap their equipment.
- **Real Shield Stance:** Equip a shield in the Dummy's offhand and toggle **Shield Stance** to test genuine frontal shield blocking and modded shield events.
- **Effects & Attributes Inspector:** View active status effects (with duration & source mod tooltips) and non-default attributes at a glance.

### Entity Mimicry (`@mod` Search)
- Simulate **any vanilla or modded creature** so *Smite*, *Bane of Arthropods*, *Impaling*, and modded entity-type checks trigger accurately.
- Smart search supports **your current language + English (`en_us`)**, **`@modid` autocomplete**, **`Living Only`** filter, **Recent** picks, **Quick Shortcuts** (`Zombie`, `Spider`, `Warden`, `Player` using your skin), and a **crash-safe 3D preview**.

![Entity Mimicry & Smart Search](https://raw.githubusercontent.com/IanIury/Training-Dummy/1.21.1/images/04_mimicry.png)

---

## Visual Studio, Themes & 3D World Panels

Customize every pixel of your menus, HUDs, 3D panels, and floating damage numbers right inside the **`Visual & Themes`** tab:

- **6 Built-In Themes:** `Dark Glass`, `Cherry Grove`, `Sculk Echo`, `The End`, `Nether Crimson`, and `Scarecrow Harvest`.
- **Custom Theme Packs:** Add your own `theme.json` + optional 9-slice `frame.png` border overlay in `config/trainingdummy/themes/<id>/` and hot-reload in-game.
- **6 Crisp Fonts:** `Default (Minecraft)`, `Clean Sans (Droid)`, `JetBrains Mono`, `Fira Code`, `Classic Serif`, and `Uniform (Compact)`.
- **CSS-Style Visual Studio:** Solid/Fade/Gradient/Rainbow/Animated Pulse borders, linear gradient panel fills, HSV+Hex color picker, customizable floating damage outlines/glows, optional RPG damage badges, and 4 floating animations (`Elastic Pop`, `Smooth Float`, `Gravity Arc`, `Direct Fade`).
- **3D World Panel Placement:** Choose `Floating (Camera)`, `Fixed Side`, or **`Base Stand (Tilted)`** resting flush on the `basePlate` edge with a **`Base Stand Tilt`** slider (`10°–75°`, default `53°`) and independent **`Always Visible (With Result)`** toggle.
- **Per-Dummy Themes + Personal Override:** Give each Dummy its own look, or toggle **`Personal Theme (Override Dummies)`** so you always see your favorite theme everywhere.

![Visual & Themes Studio](https://raw.githubusercontent.com/IanIury/Training-Dummy/1.21.1/images/05_visual_studio_themes.png)

![3D World Panel — Base Stand (Tilted)](https://raw.githubusercontent.com/IanIury/Training-Dummy/1.21.1/images/06_world_panel_base_stand.png)

---

## Combat Rankings & Server Admin Controls

Track server-wide records across three fair categories with cached player skin heads, weapon tag filters, compact large-number formatting, and a **Hit Breakdown Inspector**:

- **Highest Hit:** Ranked by **Raw Damage** on a clean, unarmored Default Dummy (optional Mimicry filter toggle).
- **Highest DPS:** Ranked by **Peak DPS** with Average DPS and hit count.
- **Pure Armor Tank:** Strictly evaluates the **4 armor slots** (ignoring potions, extra attributes, shields, and Curios) to find the **maximum single hit** an armor set can survive at **1/20 HP**.

![Combat Rankings Screen](https://raw.githubusercontent.com/IanIury/Training-Dummy/1.21.1/images/07_rankings_screen.png)

### Admin Commands *(OP Level 2)*
- `/trainingdummy rank clear` — Clear all saved ranking records.
- `/trainingdummy rank remove <player>` — Remove all entries for a specific player.
- `/trainingdummy rank lock <true|false|toggle>` — Lock or unlock recording of new records.
- `/trainingdummy rank minDamage [<value>]` — View or set minimum base damage required to enter Rankings (`0` disables).
- `/trainingdummy rank allowEntities [<true|false>]` — View or toggle whether mobs, pets, or summons can enter Rankings.

---

## Display Block & Redstone Automation

- **`Display Block`:** Link to a Dummy with the **Dummy Linker** (or use standalone in **Ranking** mode) to project a customizable 3D holographic board with adjustable size, scale, Y-offset, pitch (`-60°` to `+60°`), opacity, and theme inheritance.
- **`Dummy Management Block`:** Link one or more Dummies to emit **Continuous** or **Pulse** Redstone signals (`0–15`) for shooting ranges, DPS arenas, and adventure maps across **8 triggers**: `Damage 0-15`, `Damage >=`, `DPS 0-15`, `DPS >=`, `Survived Hit`, `Lethal Hit`, `New Record`, and `Shield Blocked`.

![Display Block & Redstone Automation](https://raw.githubusercontent.com/IanIury/Training-Dummy/1.21.1/images/08_display_and_redstone_blocks.png)

---

## FAQ & Modpack Permissions

- **Can I use this in my modpack?** Yes! Feel free to include **Training Dummy** in any public or private CurseForge/Modrinth modpack with credit/link back to this page.
- **Does it require `WorldPanel`?** No—everything is built natively into this mod. Only **Kotlin for Forge (5.3.0+)** is required.
- **Can I hit the Dummy with extreme damage?** Try dealing `>= 100,000` damage (with and without Knockback) for a hidden Easter Egg animation!
- **Bug reports & suggestions:** Please report issues on [GitHub](https://github.com/IanIury/Training-Dummy).
- **License:** MIT License.

---

### 🤖 Development Note
This project was designed and developed with **AI assistance**.

