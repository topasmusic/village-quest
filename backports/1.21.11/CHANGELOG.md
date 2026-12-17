## 2.7.0 Stable (Minecraft 1.21.11)

## What's new

- **Old Ferry Road and the Forgotten Kingdom** — Learn to read runes, investigate ruins and vaults, solve field puzzles and recover the kingdom's relics.
- **Living settlements** — Follow village news, meet travelling characters, visit market days and use caravan freight.
- **Crowns & Compacts** — Form a kingdom, serve on a Crown Council and lead road, knowledge, peace and supply projects.
- **Great Hall** — Build and dedicate a hall and display collections earned through guild and village adventures.
- **Journey Journal** — Follow illustrated paths, pin objectives and collect eligible rewards. English, German, Spanish and French are available.

[Complete 2.7.0 changelog](../../docs/release-2.7.0/CHANGELOG.md) · [Installation and upgrades](../../docs/release-2.7.0/INSTALL.md).

## 2.6.5 Stable — Living Kingdoms

- **Making amends:** Submit aid and let recovery progress while the desk is open in singleplayer.
- **A Favor for the Smithy:** Removed the pale border around the mine illustration.
- **Fuel for the Workshop:** The quest guide now explains what counts toward both goals and when the quest completes automatically.

- Choose whether to share gameplay statistics to help improve quests. Sharing is off by default and requires adult consent. You can change your choice in the Journal settings.
- Share feedback using a preset answer or send a short message separately. See the [privacy notice](https://village-quest-stats.damp-bread-3f6b.workers.dev/privacy).

## 2.6.5-unreleased.6 — Feedback controls

- Add reverse cycling with right-click, an optional 500-character message with an explicit Send action, and private operator review with 30-day text retention.
- Give the first Journal statistics question a darker frame. Include the compact consent overview and new public contact from .5.

## 2.6.5-unreleased.5 — Clearer statistics choice

- Replace the long first consent page with a short player-oriented overview: green collected-data section, red privacy section, and a brief Cloudflare/IP and opt-out note.
- Keep the complete v2 privacy notice one click away; consent remains optional, adult-only and off by default. No data collection changes.
- Use vq@topasmusic.com as the public Village Quest contact. EN/DE/ES and all three supported Minecraft lines updated.

## 2.6.5-unreleased.4 — Optional anonymous improvement statistics v2

- Require fresh adult v2 consent for the expanded scope; sharing remains off by default.
- Add active quest/chapter-time distributions, explicit partial/unknown samples, active playtime/session groups, coarse FPS/difficulty/quest-profile samples and locally computed return-day-gap signals.
- Cover special/friend stages, village stories/follow-ups, commissions, guild projects, project unlocks and freight transitions; add fixed, debounced rejection reasons.
- Add optional fixed feedback in Journal settings and a dashboard that explains distributions, sample coverage and limits. No free text or long-term player/device ID is uploaded.
- Keep local world/timer notes on the client, delete them on withdrawal, and preserve immutable retries when batching unsent reports. Retain the Making amends desk and mine artwork fixes from .3.

## 2.6.5-unreleased.3 — Making amends and optional official statistics

- Keep the Making amends desk running in singleplayer so supply turn-in and recovery time can progress.
- Remove the pale border around the mine artwork for **A Favor for the Smithy**.
- Add optional official HTTPS statistics with a fresh adult (18+) consent screen, fixed event identifiers, withdrawal and a private operator dashboard. Sharing starts off; local test consent is separate.
- Add a Windows dashboard launcher that starts the local receiver when needed and reuses it on later opens.

## 2.6.5-unreleased.2 — Mine artwork fix

- Remove the pale border around the mine artwork for **A Favor for the Smithy** in quest cards and large previews.
- Includes the existing optional gameplay statistics test from Unreleased 1.

## 2.6.5-unreleased.1 — Gameplay statistics test

- Test an optional gameplay statistics prompt in the Quest Journal and a matching choice in Journal settings.
- In local test mode, see active sessions and counts for supported quest and chapter transitions in Village Quest Stats. Statistics sharing starts off and requires consent.

## 2.6.4 Stable — Living Kingdoms

- **Ink Between Villages** now counts crafted Paper and Ink Sacs or Feathers you collect from the right mobs near the quest village.
- Partial pickups count the amount collected. Dropping and picking up your own writing supplies adds no progress.
- Successful honey and honeycomb harvests count with or without campfire smoke.

## 2.6.3 Stable — Living Kingdoms

- Add six personal roadside quests with natural Wanderers and Nightrunners, two conversation buttons, reward icons, tracker support and automatic completion. Every quest awards 4 emeralds and 2 experience levels, at most once per quest-calendar day.
- Accept delivery quests before collecting supplies; consume only the full exact bundle, without a return trip. Preserve pending rewards and report completion in the Questmaster chat format with item hover and the usual completion sound.
- Separate Core and Living Kingdoms story progress, improve personal restart and early village guidance, and retain saved reward receipts and shared contributions.
- Improve quest rules, material trackers, Peaceful alternatives, village relationships, inn furniture, traveler movement and offline party names. Fix journal summary overflow and unrelated entity interaction warnings.
- Align both supported lines deliberately while keeping their native Minecraft APIs and dependencies. Remove the temporary operator encounter tool and its forced-offer path.

## 2.6.3-unreleased.22 — Questmaster completion chat format

- Show encounter completion and rewards in the normal Questmaster chat format: gray dividers, green completed quest title, closing dialogue, rewards heading, native emerald item hover with quantity, and green experience line. Replace the separate plain completion/reward messages; keep pending rewards, payout amounts and sound unchanged.

## 2.6.3-unreleased.20 — Accept, track and automatically deliver

- Use exactly two conversation buttons: Accept and Maybe later. Accept delivery quests without having their materials; they enter the quest tracker and automatically consume the full required amount when it is in your inventory, without returning to the NPC. Food uses 2 bread first, otherwise 3 baked potatoes; partial quantities are never taken.
- Preview 4 emeralds and 2 experience levels with item icons before accepting, for all six quests. Pay once with a completion/reward chat message and the existing level-up sound, respecting sound preferences. Keep earned rewards pending when the inventory is full.
- Maybe later closes the window without declining the saved offer.

## 2.6.3-unreleased.18 — Inn opening text layout

- Keep the inn opening progress and its tooltip below the scan buttons, with a separate bounded feedback area. No timing or gameplay changes.

## 2.6.3-unreleased.17 — Small roadside stories

- Add six personal Wanderer/Nightrunner miniquests with a compact VQ conversation window, journal/track support and automatic completion.
- Reward each quest with 4 emeralds and 3 (delivery) or 4 (other tasks) experience levels; keep pending rewards when the inventory is full and limit completions to one per quest-calendar day.
- Preserve accepted tasks across death/logout, and let unfinished walking companionship resume with another wanderer.
- Reduce natural regional traveler spawn rolls by 25%, retaining existing movement, caps and cooldowns.
- Keep quest-description paragraphs and show clear task/rules/consumed-delivery headings in EN/DE/ES.

## 2.6.3-unreleased.16 — Fence tables and remembered party names

- Recognize any wooden fence with a pressure plate, closed horizontal trapdoor or wool carpet directly above as one table, for both inns and council buildings. All wool carpet colours and pressure plate/trapdoor materials are supported.
- Keep existing tables and chair-facing/range requirements. Bare fences, floating covers, open trapdoors and waterlogged furniture do not qualify; recognition uses the bounded existing scan without extra world reads.
- Explain the new furniture combinations in English, German and Spanish building hints.
- Retain party members' last known names across disconnects and save/reload, and use them in offline rosters and leave/timeout messages. Legacy records without a known name use a readable unknown-player fallback instead of a UUID fragment. A timeout no longer also announces a voluntary departure.

## 2.6.3-unreleased.15 — Travelers and honest service requirements

- Travelers retry failed walks after a finite pause, try shorter alternative directions and can walk a certified safe part of a longer route. Terrain failures no longer permanently freeze them or invent a danger state.
- Ignore hidden, inactive and calm neutral monsters when reacting to nearby danger. Starting a retreat interrupts an ordinary walk; retiring from combat alone no longer prevents friendly conversation after danger has passed.
- Share terrain-read work fairly between travelers. Pace dialogue per listener and pause a walk only when a reply was actually delivered.
- Trust service cards show actual route, story, guild-role and location prerequisites. Hover for missing steps or open the full scrollable explanation. Unlocked Dispatch opens its existing board; Convoy departure/join requires confirmation and fresh server checks.
- Rename the council's unclear “Paid trade” requirement to “Market trade” and explain which visiting-trader purchases or sales count in English, German and Spanish.

## 2.6.3-unreleased.14 — Unrelated entity interaction feedback

- Stop the Overworld route-survey warning from appearing when interacting with unrelated entities, including entering minecarts outside the Overworld. Only registered caravan NPC interactions enter the route handler.
- Keep the Overworld restriction and feedback for actual route actions. No route, quest, reward or save-state rules changed.

## 2.6.3-unreleased.13 — Final localization corrections

- Correct 13 reviewed localization keys in German, English and Spanish: quest-calendar order delivery, alternative Prosperity access, exact recognition agreements and distinct partner villages.
- Clarify Spanish story-wait settings, Beehive kit contents, container grammar and the simulated next-day admin test; qualify the German agreement status by selected type.
- Preserve unaffected text, gameplay, rewards, inventories, permissions and saved progression.

## 2.6.3-unreleased.12 — Quest text and complete rule access

- Apply the reviewed German, English and Spanish quest and dialogue corrections while preserving the texts marked to keep.
- Keep full special quest instructions available after acceptance, in the journal and in text-only interactions.
- Separate local village stories into narrative, short objectives and full rules. Show commission rules before acceptance and retain them while active.
- Make introductory board and crisis instructions scrollable with mouse, arrow keys, Page Up/Down and Home/End. Questmaster and local-story details support the same keys.
- Show full consumed delivery bundles for multistage Dailys and Weeklys using the saved quest profile, including old raw-iron deliveries and first-choice previews.
- Retain construction, time, location and consumption rules in story, companion and Pilgrim details. Show complete tonic and seal usage rules before their quests are accepted.
- Correct the first Wayfinder preview to three Netherite Ingots, use receipt-aware replay reward text and show keepsake feedback only when one is issued.
- Reward amounts, permissions, inventory transactions and saved progression remain unchanged.

## 2.6.3-unreleased.11 — Introductory Daily reward and offer preview fix

- Keep the shorter introductory Daily and its LIGHT base rewards, including after
  a personal reset; pay normally once per Daily cycle and consume the normal slot.
- Intro reward selection: eight bread or two Silvermarks. Existing same-cycle
  payout caps still prevent duplicate rewards through resets.
- Unaccepted Daily offers start with fresh objective counters; previews preserve
  the player's existing saved quest progress.

## 2.6.3-unreleased.10 — Village relationship and exact version check

- Show earned village bond and current local standing together, with reparation,
  independent attack conflicts and disabled/unavailable states clearly identified.
- Keep guild standing, expertise and network renown separate; preserve existing
  progression, sanctions, rewards and saved data.
- Require the exact same VQ version on client and server, including Unreleased revision.

# Changelog

## 2.6.3-unreleased.9 — Safe chunk unload and clearer progress

- Defer ambient adventurer removal until the server end tick, preventing entity-section mutation during chunk unload after travel.
- Confirm personal restart with `/vq reset` then `/vq reset confirm` within two minutes. A direct confirm first warns and arms the request; no generated code is required.
- Show trust against the next rank threshold with remaining points and an explicit highest-rank hint. Council screens state the separate local village bond needed for a mandate.
- Keep compound currency rewards together in quest details for every quest category.
- Resize four oversized quest illustrations from 2048×768 to 768×288, preserving the full image and aspect ratio. Master images remain outside packaged resources.

## 2.6.3-unreleased.8 — Clearer quest instructions

- Remove redundant route, daily/weekly reset and combat disclaimers from quest guidance, introductory village help, follow-ups and related journal text in English, German and Spanish.
- Keep objectives, quantities, material consumption, one-time status and necessary reward, recovery and waiting-time information. Gameplay and saved progress are unchanged.

## 2.6.3-unreleased.7 — Final RC follow-up

- Recover an undelivered Shadows courier after five continuous minutes of absence. Retire its old identity before replacement so later chunk loads cannot revive an authorized duplicate. Brief unloads and delivered warning letters retain their existing behavior.
- Resolve safe home destinations only after the second compass click. Keep bed/anchor checks, safe world-spawn fallback and the 30-minute successful-travel cooldown.


## 2.6.3-unreleased.6 — Survival and encounter reliability

- Limit biome/structure searches to one attempt per player every 30 seconds, including unsuccessful searches. Keep this deadline across reconnects and keep the existing 30-minute home cooldown.
- Return home beside a valid bed or charged respawn anchor at a checked safe exit, otherwise use a bounded safe world-spawn fallback. An anchor charge is not spent by compass travel; unsafe arrivals fail without spending the home cooldown.
- Keep caravan targets, imprint hints, village guardian checks and encounter planning in the player's actual Overworld. Story bearings cannot bind Overworld encounters in the Nether or End.
- Distinguish unloaded enemies from confirmed deaths in Empty Caravan, Shadows and False Distress. Unresolved enemies do not unlock victories or rewards. Discarded encounters recover without a free win, and stale tagged bodies are removed when their chunks load after cleanup/restart.
- Preserve unloaded courier identities, stop new courier creation after letter delivery and prevent repeated bait choices from replacing an active or won encounter.
- Require the last guild member to finish an active shared project before personal restart, preserving contributed materials and earned personal claims. Other members' projects and existing payout records stay intact.


## 2.6.3-unreleased.5 — Starreach cache candidate fix

- Skip unsuitable buried cache cells during the natural-site search, including air, ore, player blocks and foreign block entities. Continue with the next candidate; retain saved cache coordinates, progress, contents and existing ring recovery. Initial placement still rechecks its protection guards.

## Unreleased — Audit stabilization (Minecraft 26.3)

- Protect saved Starreach cache positions from overwriting replacement blocks. Only freshly validated natural sites receive a first chest; issued caches are never recreated or refilled. Keep the owned archive recovery and existing chest contents. Spatial checks use loaded nearby Overworld chunks at the existing interval.
- Keep Nether/End block changes out of the Overworld terrain history and stop remote-dimensional player coordinates from revealing Overworld quest sites. Existing protection marks and inventory/crafting progression remain valid.
- Count active book crafting independently of the paper step and show both counters together. Keep the 96-Paper/16-Book crafting and 48-Paper/16-Book delivery requirements.
- Market Day Returns now needs six different adult contacts and six adults near the bell. Goods Must Flow accepts any four working professions alongside its existing 24 trades. Keep stored and shared-party contacts.
- Tools for the Hall asks for one newly crafted, undamaged Iron Pickaxe, Bucket, pair of Shears and Shield. The four tools are consumed. The Shepherd's Call accepts every native vanilla horse armor and keeps it in the player's inventory.
- Require a locally usable market counter with reachable customer/merchant sides and nearby storage. Retain outdoor building, functional Vanilla counters and compatible saved places.
- Update English, German and Spanish instructions and progress feedback together. Existing counters are retained; already discarded historical book-stat differences cannot be reliably reconstructed.


## Unreleased — Peaceful pilgrim expeditions (Minecraft 26.3)

- All seven Peaceful pilgrim contracts explain the destination, distance, exact supplies and return check in offers and active cards. Recorded starting coordinates remain visible. End contracts explain the accepted End City requirement; materials and travel progress appear separately.
- Completion dialogue follows the recipient's saved objective mode. Contract rewards, progress and unlock credit keep their existing rules.
- Future Ash on the Pass reward offers add a four-Blaze-Rod material choice alongside the existing supplies and currency choices, providing a Peaceful source for brewing and Eyes of Ender. Previously accepted reward snapshots retain their original choices.

## In development — Progression overhaul (Minecraft 26.3)

- Add the confirmed self-only `/vq reset` for living Survival players. Reset both story slots, quests, reputation, village links, routes and VQ money; leave party/guild without deleting another member's progress or earned shared-project claims. Preserve ordinary items, placed world objects, shared village rights, previous payout receipts and cycle caps. Settle pending rewards/freight/market transfers first. Persist native reset phases and verified player/world save records; uncertain recovery stays locked.
- Store all cursor and crafting contents safely before removing VQ items, including VQ items nested inside portable storage. Refuse before removal if complete contents or rescued ordinary items cannot fit. Old personal tools elsewhere are invalidated through increasing owner generations; functional quest tools can be re-earned.
- Correct paid story, Friends and Surveyor reward previews after reset. Issue the Starreach cache ring for its actual owner/generation, preserve existing chest contents, avoid refilling a removed issue, and allow the existing archive replacement path during the cache hunt.

- Accepted freight and shared guild projects now have separate journal and tracker entries. Freight shows actual cargo, loading, arrival or settlement hold; shared projects show contributed materials. Earned project rewards remain visible after leaving the guild.
- Show independent material requirements together in the quest tracker, including completed materials until the bundle is ready. Keep each material's own count and completion color, wrap every row, and retain the next action for sequential tasks. Full hand-in snapshots also retain supplies already in the inventory.
- Shadows on the Trade Road explains Peaceful bread deliveries, merchant checkpoints and the retained nighttime schedule. Active escorts show individual bread progress and the next checkpoint coordinates. Empty Caravan explains its exact Peaceful supplies and successive route inspections. Offers and completion dialogue use the saved objective mode; chapter rewards keep their existing values.
- Night Bells Peaceful completion dialogue describes watch checks and supplied protection instead of claiming a survived raid.
- A special-quest tracker with completed work counters now shows the next missing hand-in material in a compact form, including stored-away honey supplies for the Apiarist's Smoker.

- Marius offers personal watch-supply hand-ins on Peaceful for all three stages: 16 Torches, then 8 Iron Ingots, then 16 Bread and 1 Shield. Dialogues, item rows and trackers show the current requirement; supplies are consumed on hand-in without granting combat counters or starting a raid. Existing stage rewards and payout receipts apply.
- Story trackers with completed collection counters show the actual hand-in bundle when items were stored elsewhere, instead of directing you to claim an unavailable reward.

- Make all four combat Dailys and both combat Weeklies completable on Peaceful through explicit patrol-supply hand-ins. Show exact materials in offers and trackers, validate the whole bundle before consuming anything, and use the existing party hand-in paths. Keep earned combat counters, normal-mode objectives, reward identities and cycle limits.

- Keep one ordinary cobblestone upkeep task among every village's three regular offers, including villages without bees, livestock or rare crops. Two specialist choices remain; normal daily limits, profile scaling and material-based rewards still apply.

- Explain all four Night Bells Peaceful chapters in game: right-click protection objects in different 8×8 areas, bring each exact supply, then satisfy the separate final golem and confirmation conditions. Show the bound village and a loaded unused area. Preserve older area evidence while fixing colliding area identities and merging party coordinates as complete records.
- Show concrete short actions for the night convoy, guild courier, bait caravan choice and defence, fresh shrine relay work and Lutte’s next mapped coast. Peaceful bait supplies show both materials together; searching for a coast is distinct from building at a known target.
- Display each completed part of a mixed objective consistently, using its numeric progress before wrapping. Journal and Questmaster details keep completed and unfinished parts distinct in EN/DE/ES; tracker colors no longer infer progress from translated fractions.
- Show independent materials together, or the next expedition step or artifact deed, in the short tracker. Friends and accepted village follow-ups have concise objectives; full instructions stay in the journal.
- Explain that village follow-ups are once-only, refreshing only reloads progress, and Daily/Weekly Guild trust is separate from the local village bond needed for a mandate.
- Fix GitHub #10: opening the journal or refreshing it after using the Caravan Ledger could crash with `Invalid village summary` when an inn added its opening information. The bounded summary now accepts all nine legitimate lines.
- Give Core, Kingdom, local stories, commissions and special quests separate active journal cards and stable tracker identities. A personal pin survives chapter/title changes; a legacy pin is migrated only when its old title identifies exactly one quest. The HUD shows one current objective with a two-line body budget; full details remain in the journal.
- Require matching Progression Overhaul installations before the new journal/tracker packets are sent. Mixed unreleased.2/Overhaul clients and servers are not compatible.
- Show the first story as a locked preview before the first Daily and enforce that prerequisite on the server. No Weekly is required. Journal and Questmaster explain the same next step.
- Replace the early village teaser with concrete local help, greeting, saved delivery recovery and replacement-contact steps. Kingdom guidance distinguishes preparing the Council Seat, earning Trust, requesting a mandate and confirming the building; reading a hint grants no authority.
- Separate the personal and party Core and Living Kingdoms story slots, join offers, chapter claims, ready notices and reserved bonus storage. Kingdom progress does not clear Core/local story counters or use its cooldown.
- Require an explicit party decision for each story. Offer buttons select their own slot; when two offers are open, the general story accept/decline command asks you to choose `core` or `kingdom`.
- Preserve admitted offline partners' progress and consumed-material evidence across chapter changes, leaving, reset detach and reload. Kingdom events require the same bound village; claim evidence cannot move to another village before the claim is collected.
- Migrate legacy Kingdom activity and ready evidence before validating loaded chapters; preserve reward receipts. Unsupported or damaged new lane formats are preserved and block progression until the matching version is used.
- Connect three explicit Village help tasks to the Notice Post: mixed ordinary logs, cobblestone, or eight verified ripe crop harvests. Two different introductory tasks work without a daily reset, with at most two personal starter payments overall.
- Keep accepted tasks and harvest progress through saves; cancel only unfinished work. Confirmed village loss allows an explicit replacement contact and unpaid rebuilding help, preserving earlier trust and reward records.
- Use versioned board packets with client capability checks; mixed older board formats receive a version message. Full overhaul integration and manual in-game acceptance remain in progress; no new test JAR is published for this block.

## Unreleased — Progression overhaul in development (Minecraft 26.3)

- The personal-restart data path can repeat the introductory Daily even when that cycle's rewards were already claimed. The repeat requires fresh work, grants no new rewards, and preserves normal, bonus and weekly payout limits.
- Right-click harvest verification now recognizes fully grown beetroot using its own crop age, alongside wheat, carrots and potatoes. A harmless click on a ripe crop still grants no harvest credit.
- After Village Welcome, use a valid village Notice Post for local delivery requests without registering a trade route. Local work builds the personal village bond and pays its ordinary delivery reward; network supply, renown and guild bonuses require a connected destination. Requests remain separate from local stories and afterstories.
- Boards validate the player's current village against the board's canonical village. Inactive settlements and active reparation cases retain their recovery requirements; the board explains the existing way to make amends.
- Earn Trusted with two actual village requests, or one request plus four confirmed villager trades in that same village. Trade credit starts after the first request, counts at most twice per villager per quest-calendar day, and stops at four in total. Allied still requires eight actual requests. Existing request counts and earned ranks are preserved.

## 2.6.3-unreleased.2 — Persistent quests and clearer local work (Minecraft 26.3)
- All daily/weekly gameplay cycles now share the selected real-time or Minecraft-day calendar, including village deliveries, support, reputation and trade limits.
- Notice-board delivery requests show the remaining daily wait and refresh once per second while open.
- Accepted local stories/commissions appear alongside story tracker objectives; ready work uses the existing validated, atomic final delivery automatically when its bundle is carried near the bound village. Shared Table still requires its explicit choice.
- Local story instructions state the exact actions and distances; animal selection confirms the two-animal limit and each completed 32-block journey.
- Fuel for the Workshop counts freshly mined coal pickups instead of coal-ore block breaks; its icon and EN/DE/ES labels match.
- Choose from three persisted normal Daily offers every cycle after the easier introduction. Refreshing, reconnecting or cancelling keeps the same offers and target profiles; stale entries cannot accept a different cycle's work. Normal and shard-bonus Dailies retain one shared active slot. An explicit choice keeps its quest type when a party has other work running.
- Personal reset remains disabled during development and must pass its full safety qualification before the next overhaul test candidate. The complete quest-family text review and the reset remain ongoing work.


- Keep accepted Daily and Weekly quests, target profiles, progress and reward snapshots through calendar changes, logout and restart. Normal and bonus Dailies share one active slot; late completion counts toward the delivery cycle. Shared offline members keep their bound progress and consumed turn-in requirements.
- Restore missing or deliberately removed generated Notice Posts through explicit `/vq town retrofit`. Placement stays within 10 horizontal blocks of actual village houses/jobsites, and automatic placement keeps the entire structure at least 8 blocks from players. Unsafe or unloaded sites wait for a later attempt. Generated boards have no item drop; crafted boards keep normal drops. Recovery does not replenish decorative materials.
- Remove the baked pale stripe from the small Smithy quest illustration through the existing display crop.

## 2.6.3-unreleased.1 — Travelers after dark (Minecraft 26.3)

- Meet temporary Wanderers along open roads and village edges, and independent Nightrunners at night or occasionally near shallow cave entrances. Six new named appearances have individual faces and matching role outfits.
- Right-click for a short private remark about the actual surroundings. Wanderers flee danger; Nightrunners hunt a small native monster allowlist with finite targets, attacks and pursuit. They never take over player fights, raids or Village Quest encounters.
- Player attacks cause a warning and retreat. Repeated hits by the same player can cause brief stationary Nightrunner self-defense, with only three counterattacks during the entire encounter. Pet owners are never attacked by proxy; disabling PvP disables player counterattacks.
- Encounters grant no quests, trade, resident progress, items or experience. Direct Nightrunner monster kills have no normal loot or XP; player final kills retain normal handling. Per-player/global caps, regional cooldowns, loaded-only bounded navigation and finite lifetimes keep encounters limited.
- Add three server-file settings for enabling ambient travelers and reducing their caps, independent of caravan presentation. Published 2.6.2 and other Minecraft lines remain unchanged.

## 2.6.2 — Living Kingdoms

Release date: 2026-10-25

- Talk to Simon, Lutte and Marius in illustrated quest windows with live objectives, native item tooltips and clear rewards. Raphael has his own harp illustration and conversation page.
- Pin a Journal quest in the tracker, choose whether other tasks stay visible and follow concrete next steps through all five village-story chapters.
- Read your inn’s recorded opening-time progress and remaining operating time.
- Use Simon’s green Wayfarer’s Token for 30 seconds of Speed II, with a shared five-minute cooldown per player and remaining-time messages in chat. Tokens are reusable and freely transferable; existing Simon reward feathers gain the new function.

- Fix the Guild Wayshrine loot-table error that could stop Minecraft 26.3 from opening or creating worlds (GitHub #7). Minecraft 26.2 keeps its own valid native loot format.
- Inspect actual enchantments, potion effects and both exclusive Lutte tool choices. Friends windows share a fixed size and keep scrolling separate from their action buttons.
- Simon gives three Swiftness II potions (1:30 each) for his first quest. His Weather Tonics remain freely transferable.
- Lutte’s coastal quest rewards an Unbreaking III book. His masterpiece now needs 2 ancient debris, 16 redstone and 8 amethyst shards instead of a netherite ingot; you still choose exactly one tool.
- Green names identify smaller special quest rewards, including the token, Watch Seal and Weather Tonic. Major story artifacts retain gold names; the Watch Seal retains its owner restriction.
- Retain existing story progress, party sharing, saved reward choices and safe inventory delivery. English, German and Spanish guidance matches the updated requirements and effects.


## 2.6.2-unreleased.5

- Keep every Friends guest and conversation state at the same fixed window size, including Raphael; lift names inside their gold plaque. Long text scrolls above the separate hint and action rows.
- Inspect actual quest items and rewards with native item tooltips, including enchantments, potion tier/duration and both exclusive Lutte tools. Show XP as experience and currency in the existing 10-Silvermarks-per-Crown denominations; payouts are unchanged.

## 2.6.2-unreleased.4

- Compact Friends conversations to their content, keep the scroll hint above the action row and clear of the wood/ivy/lantern frame, and bound action widths without chat-label brackets.
- Use a centered name plaque, quiet gold section rules, larger readable body/item icons and reward cards with native money/experience/item icons. Keep quantities and Lutte's single tool choice unchanged; normalize Marius reward labels across EN/DE/ES.
- Give Lutte's coastal signals and Marius's iron-golem repair their own matching pixel-art illustrations. Keep all twelve Friends previews first in the admin UI tour, including Raphael's informational harp/lore page.

## 2.6.2-unreleased.3

- Give Raphael a medieval harp illustration and his existing composition lore in a purely informational window, without a quest or reward. Rejected stale conversation clicks now acknowledge the current view so controls remain usable.

- Right-click inn guests for a shared illustrated quest window with story, live progress, rewards and contextual actions. Retains Lutte’s chart/survey and tool choice, Marius’s readiness and Simon’s later herb deliveries; completed series and Raphael show lore.
- Put twelve isolated Friends previews first in `/vq admin uitest`. Scrollable content and keyboard controls support long EN/DE/ES text and small GUI sizes.
- Simon’s first reward is exactly three native Swiftness II potions (1:30 each), alongside the existing currency and experience.

## 2.6.2-unreleased.2

- Fix Guild Wayshrine loot-table loading on Minecraft 26.3, which could prevent opening or creating a world (GitHub #7). Use the native 26.3 block-state predicate while retaining the lower-half and explosion drop guards.
- Retain the quest pinning, village-story guidance and inn opening-time improvements from unreleased.1.

## 2.6.2-unreleased.1

- Pin an active Journal quest in the tracker and choose whether other tasks remain visible. The chosen task stays in place while other pages rotate; on very small displays its heading remains visible. Personal choices are saved separately for each world/server and player. Finished or replaced tasks release their pin.
- Follow a concrete next action through all five chapters of A Place at the Table, using the actual recorded target, earned buildings and confirmed deeds. A pinned task also becomes the Journal home page's preferred task.
- Read the inn's opening-time progress and remaining observed operating time at its anchor, with an explanation of pauses and resets. Village reports label the time as last recorded; rare guest arrivals still have no guaranteed arrival time.
- Add matching English, German and Spanish guidance. Quest requirements, rewards, market rules, guest chances and saved progress remain unchanged.

## 2.6.1 — Living Kingdoms

Release date: 2026-10-24

- Keep the Daily and Weekly reset timers fully inside the Quest Board parchment, including wrapped text, with the hover area moved to match.
- Place a compact Guild Notice Post when a full Guild Corner has no safe site. Improve forest and existing-village retrofit, recover failed reservations, and prevent removed boards from becoming a renewable item source. Buildings, containers and unloaded areas stay protected.
- Find unlocked Village Quest recipes in the general crafting search. Keep different outputs in separate entries and use any native plank type in Council Seat, Market Desk, Trader Stall and Notice Post recipes.
- Keep two-line quest titles clear of Daily/Solo labels, preserve manual scrolling during updates, and sample the correct top surface on living maps.
- Exclude babies from village quest conversations and introductions. Show reachable building furnishings when a high roof is outside the selected scan while retaining roof and room-separation requirements.
- Follow clearer guidance through all five village-story chapters. Revised English, German and Spanish instructions explain the actual objectives, counters, deliveries, materials, books, equipment and rewards without changing their requirements.

## 2.6.1-unreleased.3

- Clarify English, German and Spanish quest instructions and progress labels. The Master's Edge now names the required books and all five equipment pieces, explains the four valid protection enchantments and distinguishes purchases from equipment hand-in.
- Match material, block and villager profession names to Minecraft 26.3, including German Strohballen, Honigwabe, Amethystscherbe, Eisenharnisch, Eisenbeinschutz, Grobschmied and Geistlicher, and Spanish Librería/Estantería, Apiario, Hierro en bruto and Cubo con agua.
- Explain honey harvest counts, animals fed for breeding, block versus item counts, staged crafting and consumed deliveries. Name exact contents of beekeeping and writing-room supply packages. Keep quest conditions, quantities, rewards and existing saves unchanged.
- Correct Spanish personal address and grammar. Retain the medieval quest voice, existing item identities and all placement, recipe, village and map fixes from unreleased.2.

## 2.6.1-unreleased.2

- Place a compact Guild Notice Post when the full village structure has no safe site, including forests and existing villages. Retrofit now searches nearby clearings densely and recovers failed reservations or missing saved boards. Clear necessary natural foliage/tree blocks while protecting buildings, containers and deliberate board removal.
- Find unlocked Village Quest recipes in the general crafting search. Keep different crafted items in separate recipe-book groups; Council Seat, Market Desk, Trader Stall and Guild Notice Post recipes now accept any plank type.
- Exclude baby villagers from quest conversations, village introductions and their adult population check.
- Show reachable Council Seat furnishings when a high roof is outside the small scan area, while retaining the roof requirement and separation from neighbouring buildings.
- Explain all five village-story chapters in game, including crafting, local village bonds, staff, freight and project recognition. Simplify building help in English, German and Spanish; call the Spanish chair “Silla del consejo”.
- Retain the Quest Board title/scroll and terrain-map fixes from unreleased.1.

## 2.6.1-unreleased.1

- Keep two-line Quest Board titles clear of their category and Solo/Party label.
- Preserve the quest list's scroll position during server updates, including long Special lists. A replacement selection is still brought into view when its previous quest disappears.
- Sample the actual top surface on living maps. Thin terrain or structures above air no longer leave parchment holes because their visible top block was skipped.

## 2.6.0 — Living Kingdoms

- **Give your village a name and a future.** Follow A Place at the Table, establish a Council Seat, inn, market and storehouse, and earn five stages of village recognition through real work. Build the places yourself and use their checklists to make them ready.
- **Meet the people behind the buildings.** Named leaders, innkeepers and storekeepers remember their village and its achievements. Staff rest, move around their buildings and seek safety when danger approaches. Rare inn guests bring new faces and personal adventures.
- **Trade at a market of your own.** Assign up to five trader places, welcome visitors from connected villages and discover regional assortments. Home needs, village bonds and personal trust shape the prices and goods on offer.
- **Bring communities together.** Negotiate trade, supply and friendship agreements, host visiting leaders and help settle shortages. Real deliveries can strengthen a trading relationship; difficult loyalty choices have consequences that you can work to repair.
- **Travel with Simon, Lutte and Marius.** Gather herbs and stories for Simon, chart coastal signals with Lutte, or stand watch with Marius. Earn a Golden Weather Tonic, choose Lutte's crafted weapon or pickaxe, and claim your personal Village Watch Seal. Raphael joins the inn visitors with conversations of his own.
- **Rediscover your earned tools.** The Village Seal helps inspect your buildings. The Unwritten Promise takes experienced adventurers on a five-chapter journey using their personally earned guild tools, with a lasting charter choice at its end.
- **Make the adventure suit your world.** Optional journal settings let owners choose real-time or Minecraft-day Daily/Weekly resets, adventure difficulty, the story pause and caravan presentation. Personal tracker, minimap, sound and speech settings remain yours to choose.

## Bug fixes and improvements

- Enjoy refreshed parchment, wood and brass screens, illustrated quest entries, clearer objectives and rewards, readable village reports and more useful maps. The familiar Journal remains at the heart of your adventure.
- Keep track of active quests with a paged tracker and quieter combined world news. Routine arrivals and guest reports give the Journal room to breathe; urgent events still speak up.
- Continue existing worlds with their earned progression. Building repairs and relocation retain village identity, lost earned tools remain recoverable, and reward collection keeps gifts available when your inventory is full.
- Benefit from clearer trade confirmations, safer interrupted transactions, more reliable guest and coastal-signal progress, and fixes to saved signal loading and minimap restoration.
- Find revised English, German and Spanish dialogue, instructions and item descriptions throughout the new adventure.

- Refine Raphael’s face and beard, align remaining title icons, and retire the temporary administrator quest tour while preserving saved NPC records.

## 2.5.0 — Bonds & Bounty

Release date: 2026-10-12

Village Quest 2.5 — Bonds & Bounty brings personal village trust, living caravan journeys and gifts earned through your work. Continue your existing world with matching content on Minecraft 26.3 and 26.2.

### New features

- Meet persistent named caravan crews with Masters, Traders, Guards and Couriers, five route liveries, 23 project-owned character skins and an optional pack mule. Inspect each journey, its cargo, road conditions and incidents at the Caravan Master.
- Send Regional Dispatches between connected villages, continue five village stories with Afterstories, and organize three-route Guild Convoys after The Bells of Concord.
- Restore abandoned villages through resettlement while preserving their identity, history and connections. Routes and local work pause until the settlement recovers.
- Build personal Guild and local village trust through confirmed deeds. The Journal and Trust desk explain standing, services and recent history; material aid, recovery time and probation offer a path to making amends.
- Choose village gifts after turning in qualifying Daily, Weekly, Pilgrim and final Story quests. Select supplies, work packages, unlocked diamonds or extra Silvermarks. Each eligible party member receives a full personal package alongside the existing base rewards.
- Postpone a gift and collect it later at the Questmaster or with `/vq rewards claim`. Collection entries show how many gifts await and open the oldest first; full inventories keep remaining items safely stored with their potion and enchantment components.
- Discover six fixed Pilgrim bundles through matching reputation and village projects. Nether supplies unlock after Watch Bell; rail and leather bundles follow Forge and Pasture Charters. First completions of town stories and commission types grant a one-time Silvermark bonus.
- Explore a unified wood, parchment, brass and teal interface, with compact reward choices, native item and coin previews, clearer Pilgrim cards, and refreshed Trust, Journal, map and Dispatch views.
- Use cooperative quest parties in shared LAN and mod-hosted worlds as well as dedicated servers. Operators can inspect the interface through the permanent, non-destructive `/vq admin uitest` tour.

### Bug fixes and improvements

- Corrected Guild Corner placement beside village buildings and paths, including current Minecraft template formats, while protecting existing builds and removed posts.
- Fixed reward-window crashes and doubled text, clipped Pilgrim headings and scrolling, map/frame gaps, and the unresponsive return from Dispatches to Trust in singleplayer.
- Village gifts appear only under Rewards. Choosing Later shows a collection reminder; a limit of eight open gift offers prevents a growing backlog while preserving already earned gifts in older saves.
- New Smith Smelting contracts on NORMAL collect and smelt 51 fresh raw iron and hand in only the ingots. New peaceful End contracts also require visiting an End City after acceptance; existing accepted contracts keep their original conditions.
- Reworked The Master's Edge with two visible objectives and exact equipment checkmarks. Buy the required enchanted books after acceptance, then hand in protected iron armor and a Sharpness diamond sword; existing saved book milestones remain valid.
- Balanced new delivery rewards around material value and transport, limited new freight and Dispatch acceptances to three per real daily reset, and capped passive caravan income at 15 Silvermarks per online hour across the network. Existing wallet funds, freight contracts and prepaid orders are retained.
- Improved partial freight returns, saved convoy cooldowns, village anchors, offence attribution and completion receipts across reloads. New personal trust begins neutral in existing worlds without retrospective rewards.
- Updated English, German and Spanish wording, progression guidance, prices and item names. The Questmaster exchanges a valuable Magic Shard for another daily task; fresh-offer notices arrive about 20 seconds after login.

Requires Minecraft **26.3**, Java **25**, Fabric Loader **0.19.5 or newer**, and Fabric API **0.161.0+26.3 or newer for this Minecraft version**. Install the matching Village Quest version on both client and server.


## 2.5.0-unreleased.20 — Bonds & Bounty (in development, Minecraft 26.3)

- Removed the temporary reward-testing admin command and its item/currency granting subcommands after acceptance. Normal earned reward collection and the permanent UI tour remain available. Existing saved rewards are retained.

## 2.5.0-unreleased.19 — Bonds & Bounty (in development, Minecraft 26.3 only)

- Trust on an unconnected village board explains the next step; new Questmaster offer notices wait approximately 20 seconds after login.
- Regional Dispatches uses the Notice Board layout, and returning from Dispatches keeps Trust responsive in singleplayer.
- Corrected EN/DE/ES spelling, encoding, item identities and progression context. Pilgrim headers and scrolling, first-favor subtitles and Atlas project descriptions show their complete intended content.
- Lens offers, objectives, completion and lore share the actual two-village survey target. Offline language/context/glossary checks and expanded layout/navigation regressions now gate tests and builds.
- Rebuilt both native Minecraft lines with all current source corrections. Previous .18 and Stable artifacts remain unchanged.

## 2.5.0-unreleased.18 — Bonds & Bounty (in development, Minecraft 26.3 only)

**Changes developed after the .18 candidate build (included in .19):**

- Cartographer's Lens offer, objective, completion and lore now share the actual survey target; the requirement remains two villages. Added an offline language/context/glossary gate to tests/builds and CI, with explicit reviews for changed texts and mechanic sources, plus full localized Pilgrim scroll and repeated Notice Board/Dispatches navigation regressions. No automated computer use or game start is required.
- Rechecked EN/DE/ES with quest and item context: consistent currencies, profession reputation, compass and ledger names; corrected the spider-fang contract, first-route project explanation, and applicable progression instructions. Added contextual localization regression guards. Pilgrim contract headers sit higher, scrolling keeps whole text lines visible, first-favor subtitles use the full width, and Atlas project cards show complete effects and chronicles.

- Reviewed EN/DE/ES localization throughout: repaired damaged UTF-8 separators, umlauts and accents, corrected spelling/grammar and mistranslated quest or item descriptions, and fixed the German route-upgrade price display. Quest requirements and quantities remain unchanged. Resource validation now rejects damaged Unicode and invisible control characters.

- Regional Dispatches now follows the Notice Board's compact parchment layout, with an icon, a heading, wrapped unavailable-state guidance and a matching footer. Freight offers retain their send and claim actions.
- Returning from Dispatches no longer leaves Trust unresponsive in singleplayer. Notice Board and Dispatches keep the world running while open, like the other interactive boards.
- Clicking Trust before a village is connected now shows an explanation directly on the Notice Board, with the next progression step and alternative access points. Disabled server Trust has its own explanation. Existing access rules remain.
- New Questmaster offer messages and their sound wait approximately 20 seconds after login. Quests remain immediately available; reconnect starts a fresh wait and existing notification receipts prevent duplicates.

- Fixed trader bundles now require matching personal reputation or village projects: Nether after Watch Bell, Rails after Forge Charter, Leather after Pasture Charter, Light at25Crafting, Provisions at25Farming; Healing retains25Monster Hunting. Both display and purchase enforce these gates.
- Postponed gifts are grouped per category at the Questmaster with a pending count and oldest-first collection. New gift offers are limited to eight including accepted tasks; older queues remain intact and collectible.
- The Questmaster's Call now presents a valuable Magic Shard exchanged for another task, with EN/DE/ES text. Updated Pilgrim prices, rotations and collection wiki.

## 2.5.0-unreleased.17 (in development, Minecraft 26.3 only)

- Village gifts (Beigaben) appear only under Rewards, no longer inside Daily/Bonus, Weekly, Story or Pilgrim objectives. Updated EN/DE/ES terminology and parcel labels.
- Choosing Later keeps a completed-quest collection entry at the Questmaster, with a Collect gifts action that opens that exact personal saved choice. Entries survive new quests/reset/reload and disappear after collection.
- Pilgrim parchment now reaches the wooden frame without old top/bottom strips; the offer title clears the card rim, trade slots have balanced spacing and unaffordable prices use readable warm ink.

## 2.5.0-unreleased.16 (in development, Minecraft 26.3 only)

- Reward tabs now show native item/coin icons. Centered reward rows include actual Minecraft item models, complete potion/enchantment components and total quantities across split stacks; currency uses Crown/Silvermark icons. Hover retains full reward details.
- Updated the Pilgrim trader interior to the Quest Board card style, with complete borders, clear section headings and the shared teal selection accent. Trading, prices, contracts and scrolling retain their existing rules.

## 2.5.0-unreleased.15 (in development, Minecraft 26.3 only)

- Extra packages are chosen after successful quest turn-in. Options and quantities remain frozen at acceptance; Later/ESC keeps the earned choice for `/vq rewards claim`, save/reload and later quests. Previously chosen accepted packages retain their automatic payout; each eligible party member receives a full personal package.
- Compact 320 Ã— 180 parchment reward panel with a new VQ wood/gold/teal background and clear text without shadows.
- Temporary admin test flow: `choose <ID> [profile]` prepares a test quest, `complete` opens the earned reward choice, confirming pays once.

## 2.5.0-unreleased.14 (in development, Minecraft 26.3 only)

- Fixed the reward selection screen crashing with "Can only blur once per frame" when opening a package choice. Minecraft26.3 already draws the screen background; the reward panel no longer requests a second background blur.

## 2.5.0-unreleased.13 (in development, Minecraft 26.3 only)

- Fixed `/vq admin rewardtest choose` rejecting namespaced package IDs such as `daily:SMITH_SMELTING`. Package IDs and optional LIGHT/NORMAL/HEAVY profiles now parse without quotes; package/profile Tab suggestions produce executable commands. Unknown profiles and extra arguments are rejected before opening a choice.

## 2.5.0-unreleased.12 (in development, Minecraft 26.3 only)

- Added temporary operator-only `/vq admin rewardtest` for actual reward choices, profile variants, one-time test payouts, fixed shop samples, first-completion bonus and saved collection. Separate test slots preserve active quests; Stable builds cannot use the command.

## 2.5.0-unreleased.11 (in development, Minecraft 26.3 only)

- Added visible, deterministic extra reward choices for qualifying new Dailies, Weeklies, Pilgrim contracts, Story finales and the Concord. Each eligible party member receives their full chosen package. Existing base rewards remain.
- Freeze chosen quantities and complete potion/enchantment components at acceptance. Full inventories retain earned items in saved storage; `/vq rewards claim` collects what fits. Existing accepted contracts receive no retroactive extras.
- New Smith Smelting contracts collect and smelt 51 fresh raw iron on NORMAL and hand in only 51 ingots. Old accepted contracts retain their 102-ore / raw-iron-and-ingot objectives. New peaceful End contracts additionally require visiting an End City after acceptance.
- Added eight Silvermarks once per newly accepted first Guild Town story/commission type; the saved type receipts survive progress resets. Replaced the two supply shop packages and added Nether, light, rail and leather packages with fixed contents and prices. Older prepaid orders retain their previous contents.
- Added EN/DE/ES choice screens, saved reward previews and collection messages. Diamond alternatives require the vanilla Diamonds advancement; progression suggests a package without changing reward amounts.

## 2.5.0-unreleased.10 (in development)

- New Guild Corners search beside actual village buildings and paths, with a bounded 12-block proximity limit, rather than empty forest inside a village's overall bounding rectangle. Existing corners and building/player-edit protection remain unchanged.
- Enabled quest parties in shared LAN worlds, including mod-hosted sessions with joined guests. The LAN host can now use the Questmaster party drawer; saved parties load after sharing the world and persist when the shared session closes.
- Fixed Guild Corners failing to spawn on Minecraft 26.3 because their runtime template validator still expected the older block-state NBT format. Generic and desert presets now pass validation after Minecraft data fixing; terrain protection and removed-post safeguards remain in force.
- Balance review: passive caravan income uses a saved online-time budget of 15 Silvermarks per hour across the network, independent of Minecraft days and offline catch-up. Existing wallet funds and escrow remain intact. New freight and regional commissions share three acceptance slots per real daily reset; accepted old freight retains its original payout.
- Delivery rewards now separate material value and bounded transport/risk payments, with consistent wheat/bread/hay ingredient ratios. Prosperity ranks cost 2/6/14 Crowns; Festival and Ceremony now deliver their advertised 4/8 Silvermark minimum bonuses. Daily, Weekly, Pilgrim, one-time Story and cooperative XP rewards are unchanged.
- Third UI audit: Trust is 10% smaller with matching pointer scaling, the Pilgrim left footer moves inward, opaque backing closes Notice Board side gaps, and Wayshrine/Caravan maps sit beneath parchment rims. Wayshrine rename text no longer has a dark doubled shadow. Tour prices, payouts and the Pilgrim contract use production data instead of the fictitious three-Crown wheat contract.

- Follow-up UI audit: restored all five Prosperity tabs in the tour, added warm hover feedback to teal primary actions, widened Village requests, inset notice-board parchment within continuous wood rails, and centered the Resettlement/Pilgrim footer hints. Caravan journey, arrival, road status and cargo now have subtle grouped fields. Wayshrine/route-map perimeters use the continuous Atlas frame, and taller Wayshrine destination cards keep both name lines and costs inside their borders.
- Combined newly available Daily, Weekly and Story offers into one lore message and one notification sound per check, with all seven combinations localized in EN/DE/ES. Existing saved notice markers and notification preferences remain effective.
- Compressed Caravan Master, Regional Dispatch and village journey layouts by approximately 30% in area while retaining readable text. Journey actions share a centered footer, primary actions use teal, and story choices have equal compact buttons.
- Fixed overlapping Trust village cards, slimmed Making amends and Resettlement actions, aligned Pilgrim wallet/Rumor/footer text, and contained contract titles in a fixed selector with previous/next arrows for multiple contracts.
- Corrected Prosperity tour icon references, contained Notice Board currency icons and Wayshrine destination labels, matched map-board rails/corners to the shared artwork, and placed the standalone Guild Path map beneath the transparent Atlas frame.
- Fixed the admin UI tour showing smaller boards than normal gameplay; previews now retain the original responsive size and pointer coordinates.
- Fixed clicks on the admin UI tour's Back, Next, Finish and Exit controls on Minecraft 26.3.
- Replaced individual admin UI previews with permanent `/vq admin uitest`: a guided 43-step tour with Back, Next and Exit, isolated example data and inert gameplay actions.
- Aligned Journal, Quest Board, Trust, Caravan and Notice Board spacing around parchment footers and shared compact controls. Journal next-action hints wrap, progress details use two columns, and Quest Board objectives/rewards precede descriptions.
- Notice Board selection uses a side accent instead of a misleading full-width bar; rewards and village aid are labeled. Pilgrim prices use currency icons, unavailable prices are neutral, and the redundant Buy outline is removed. Wayshrine destinations use compact wrapped names and only occupied rows are framed.
- Refined the wooden frames' exterior contours and matched both edges of the Quest Board title plaque while retaining the current wood artwork. Removed the rectangular backdrop visible outside the ornaments.
- Quest Board names can use two lines, category counts sit beside their headings, and status labels are compact. A single selection stripe, slimmer inset scrollbars and actions inside the parchment improve spacing; shared buttons retain narrow fixed borders.
- Removed the black exterior fringe from the seven shared wooden frames using transparency, preserving the existing wood grain, corner ornaments and inner shadows.
- The reminder that a Questmaster is already nearby now uses gray text.
- Closed transparent gaps at wooden frame joins and matched their shading to the adjoining rails, removing lighter rectangular patches under the corner ornaments.
- The Trust desk uses subtle parchment insets with more space around its progress bar and a compact Making amends empty state.
- Messages explaining features that are still locked now use calm gray text, including the Journal's Map action, route upgrades, project services, Shop offers, Convoys and story access.
- Unified the warm wood, brass corners and blue-green stones across the Quest Board, Journal and Guild Atlas, Trust desk, Prosperity, Notice Post and journey pages, Caravan Master, Regional Dispatches, Wayshrines, route map and Pilgrim trader frames.
- The Trust desk now has three illustrated sidebar sections: Trust, Making amends and Resettlement. Fixed cards group standing, services, material aid and village recovery without vertical scrolling; arrows switch villages and support offers. Village labels use coordinates without technical world identifiers.
- The Caravan Master's journey view uses an open parchment layout with consistent text sizes, a clearer progress bar and a centered percentage badge, without a second inner window.
- Trust and Caravan Master hints are compact, wrapped and kept within the screen at different GUI scales. Trust hints describe the hovered section rather than repeating the entire rule list.
- Cleaned stray Quest Board edge pixels and centered its Trust button within the header.
- Added a gold VQ emblem to both Questmaster clothing layers, with space separating it from the suspenders, and removed the two detached pixels below the chin.
- Rebuilt the shared exterior rails and corners with continuous artwork and a consistent transparent gutter, preserving the gold corners and blue-green stones without protruding rectangular patches.
- Adjusted all five plaques' held-item poses so the player holds them close to the hand.

## Withdrawn: 2.5.0

Released and withdrawn: 2026-10-04. Current stable release: 2.4.2.

Village Quest 2.5 â€” Roads of Concord brings living caravan crews, village recovery and personal trust to the roads between your settlements.

### New features

- Meet persistent named caravan crews with distinct Master, Trader, Guard and Courier roles, five route liveries, new character skins and an optional pack mule in Full visual mode.
- Open the Caravan Master's journey view to inspect road conditions, incidents and cargo, or trade with the caravan's merchants.
- Send Regional Dispatches between connected villages through actual source, hub and destination arrivals, including villages of the same identity.
- Continue all five local village stories with Afterstories, and organize three-route Guild Convoys after The Bells of Concord with escort credit and Chronicle memories.
- Help abandoned villages recover. Routes and local work pause while a settlement is unavailable and resume with its existing identity and history when it is resettled.
- Earn personal Guild trust and local village trust through confirmed deeds. The Journal's Villages, Trust and Chronicle views explain your standing, recent history and available services.
- Make amends for proven attacks through material aid, online recovery time and probation. Caravan crews have persistent lives, guards defend against proven attackers, and safe freight claims survive an interrupted journey.
- Enjoy clearer route distances, travel estimates, identity origins, Dispatch offer details and standing-based caravan purchase limits. Respected standing adds a fixed 5% bonus to newly accepted Regional Dispatches.

### Bug fixes and improvements

- Reworked The Master's Edge with shorter lore, two visible objectives and exact equipment checkmarks. Buy the requested enchanted books from villagers after acceptance, then supply protected iron armor and a Sharpness diamond sword; existing saved book milestones remain valid.
- Improved freight returns: offline claims combine safely by cargo type, and partial Dispatch returns remain claimable when your inventory is full.
- Preserved completed-deed receipts across save/reload and reputation configuration changes, preventing repeat trust rewards.
- Corrected caravan offence attribution, delayed fire/fall attacker evidence, first reconciliation access and pack-mule trust consequences.
- Improved saved convoy cooldowns, village anchor handling, painting lifecycle tracking and server validation of Notice Post and Dispatch interactions.
- Updated English, German and Spanish guidance throughout the new systems. Existing saves start the new personal trust system at neutral without retrospective rewards; permanent village bonds and expertise remain separate.

## 2.5.0-unreleased.9 (in development)

- Daily, bonus Daily and Weekly completions now consume their durable trust receipts while social reputation is disabled. Re-enabling cannot reward the same saved completion later.
- Dispatch and Notice Post entrypoints reject dead/spectator players, wrong worlds and unloaded nearby anchors before reading blocks; forged requests cannot trigger chunk loads through these paths.
- Added focused replay/reload and physical-anchor regressions following the independent .8 audit checklist.

## 2.5.0-unreleased.8 (in development)

- Caravan crew and mule offences now affect their saved route destination, including while travelling through unrelated villages or visiting the owner's yard. Stale removed-route entities cannot create a new offence for another connection.
- Consecutive fire/fall damage preserves a proven attacker until the original ten-second deadline; known new attackers replace the old cause. Pack mule deaths now reduce local trust by45 and leave it at mostâˆ’45.
- Affected village Notice Posts can open the first reconciliation case after administrative/imported negative trust. Existing questmaster and Homestead alternatives remain available.
- Village protection saves loaded anchor heights at registration, normal chunk load and startup. Invalid individual anchor metadata remains available for repair without assigning guilt. Convoy reloads retain all unexpired guild cooldowns and subsequent starts remove expired history.
- Cancelled Dispatch freight returns only into available ordinary inventory slots. Partial quantities remain saved for later collection instead of dropping on the ground; English, German and Spanish explain the remaining claim.
- Painting name cleanup now tracks loaded paintings rather than scanning every loaded entity each second. The26.3 GUI adapter uses the project's own namespace to avoid providing a class under Minecraft's namespace.

## 2.5.0-unreleased.7 (in development)

- Added personal Guild trust and local village trust, independent of permanent bonds, skill expertise, guild prestige and money. Confirmed quest, village request, Dispatch, Convoy, incident, resettlement and first story completions earn bounded, replay-safe trust. Existing saves begin neutral without retrospective rewards.
- Introduced measured consequences for accepted attacks against registered villagers, caravan crews and pack mule: a small first-hit warning, temporary work restrictions, persistent personal cases and active reparation with ordinary wheat, planks and iron. Online life timers and two-deed probation provide a reachable return without story lockouts.
- Caravan members now have saved logical lives. Real deaths interrupt the affected trip, preserve safe freight claims and replace the lost member only at a later safe departure; cleanup, ferry projection and chunk unload preserve living identities. Guards defend only against proven attackers inside a bounded road leash, while other crew retreat.
- The Network Journal now separates Villages, Trust and Chronicle. Native Notice Post/Questmaster aid views validate session, anchor, case, revision and inventory on the server; caravan views report personal standing and actual purchase limits. Added English, German and Spanish text, separate Expertise labeling, configuration options and operator tools.
- Caravan purchase limits now follow the configured Daily reset, with standing limits 2/4/5/6 and blocked cases 0. Respected players receive a rounded, acceptance-fixed 5% bonus on new Regional Dispatches. Existing completion/refund/story/Vanilla/Wayshrine paths stay accessible.

## 2.5.0-unreleased.6 (in development)

- Rewrote The Master's Edge around restoring the forge's knowledge and supplies. Short story paragraphs and a separate rule note replace the long technical instructions in English, German, and Spanish. Both objectives are visible from the start: two book purchases and a checklist showing each of the five qualifying equipment pieces. Missing-item messages explicitly name a protection enchantment. Purchase, equipment, hand-in, and saved-progress rules are unchanged.

## 2.5.0-unreleased.5 (in development)

- Redesigned The Silent Forge's final chapter, The Master's Edge: after accepting, buy one Sharpness book and one book with any of the four vanilla protection types from villagers. Found or previously owned books no longer grant new purchase progress. Existing saved book milestones remain valid.
- Hand in one of each iron armor piece with a vanilla protection enchantment and a diamond sword with Sharpness, at any level. Equipment from any source, including already enchanted or damaged items, counts; crafting and anvil event milestones are no longer required. The five equipment pieces are consumed, books are retained. Updated English, German, Spanish, and wiki instructions.

## 2.5.0-unreleased.4 (in development)

- Replaced the Pilgrim, Questmaster, and Traitor textures with the approved 2.5 designs: new role-specific clothing and their TopasMusic-authored heads. All 23 active entity skins now use project-owned artwork. Removed five unused complete caravan texture files, preserved their project-owned head sources for reproducible builds, and updated the bundled asset and license notices. No gameplay rules changed.

## 2.5.0-unreleased.3 (in development)

- Reworked all 20 caravan crew skins with detailed, role-specific clothing in all five route colors. Each role now uses the matching original caravan head texture, including every side and outer layer, plus the original one-pixel beard transition above the collar.

## 2.5.0-unreleased.2 (in development)

- Fixed the caravan pack mule renderer's saddle model layer. The incorrect base mule layer caused a resource reload error and could leave the client on a black screen after the Mojang loading screen.

## 2.5.0-unreleased.1 (in development)

- Began Roads of Concord on Minecraft 26.3: persistent named caravan crews with role and livery skins, a small caravan trade interaction, and an optional route-guided pack mule in Full visual mode.
- Villages now keep a shared active, abandoned, or recovering life state. Abandoned settlements suspend their routes and ordinary local work; stable resettlement restores the same village and connection history. The Notice Post and route map explain the state.
- Village loss and recovery enter the Chronicle once per cycle. Existing Trade Guild freight is held through a settlement closure and returned safely if its contract ends.
- Regional Dispatches now start from a connected village's Notice Post, move cargo on the actual sourceâ†’hubâ†’destination caravan arrivals, and keep freight safe across route loss and settlement recovery. Same-identity village pairs are supported; delivery and cancellation enter the Chronicle. Caravan Masters now open a compact, server-backed journey, incident, road and cargo view with owner-only access to the route map.
- Five local Afterstories now follow completed village stories at their original Notice Posts. Each preserves its requested supply across saves and route changes, pauses while the settlement is unavailable, pays once, and leaves a personal Chronicle entry.
- Guild Convoys now unlock after the Bells of Concord and relay through three existing connections and their named crews. The saved guild journey follows actual hub and village arrivals, pauses with route or settlement downtime, and credits signed-up guild escorts once when they are present at a village arrival. Guild and personal Chronicle entries, a prestige title, route-map markings and Master dialogue report the trip.
- The route map now explains each village identity from its saved discovery evidence; older village records explicitly show when that evidence was not recorded. Route tooltips and survey messages show direct and surveyed distance, approximate one-way time, land/ferry stages and a warning for unusually long journeys without imposing a distance limit.
- Regional Dispatch offers now have distinct names for each same-identity exchange and each mixed-identity destination. The name follows the saved cargo through the Notice Post and Caravan Master text; full offer details are available on hover.
- Offline Trade Guild freight refunds now accumulate by contract type across repeated failures and return in valid item stacks, avoiding mailbox exhaustion while preserving older saved refunds.

## 2.4.2

Release date: 2026-09-23

### New features

- None. This hotfix focuses on caravan route reliability.

### Bug fixes and improvements

- Surveyed land routes now recognize connected passages through tunnels and stairways, including walkable stairs and slabs beside the straight line between recorded points. Stair markers near route endpoints retain their recorded height.
- Visible caravans follow shorter sections of the recorded route and avoid unsafe shortcuts over fences or toward higher terrain. Followers stay with the route; ferry docks and previously recorded routes remain compatible.
- If a segment is genuinely blocked, the survey error now names its two recorded endpoints and suggests where to check the road.

## 2.4.1

Release date: 2026-09-23

### New features

- Village Quest 2.4.1 brings the complete Guild Comes to Town adventure to Minecraft 26.3, including Village Contacts, five local stories, Cross-Village Commissions, shared Guild Projects, and The Bells of Concord.
- Guild Notice Posts now guide your first village favor, introductions, local stories, and Shared Table choices in a dedicated village journey interface. Connected villages keep their request page as a second board tab.

### Bug fixes and improvements

- Updated Village Quest for Minecraft 26.3 and its current Fabric and input APIs while preserving existing progression and save data.
- Quest Tracker and Journal welcome hints now describe the configurable tracker position correctly; the default is top-left.
- Opening a Guild Notice Post no longer leaves an unnecessary hand-swing animation when its interface closes.
- Admins can preview the boardâ€™s journey stages with `/vq admin uitest noticejourney` without changing quest or world progress.

## 2.4.1-unreleased.1 (Minecraft 26.3 parity candidate)

- Aligned the 26.3 candidate's Village Quest version with the requested 2.4.1 release pair. Its guided Guild Notice Post journey and preview commands are being matched on Minecraft 26.2 before release.

## 2.4.0-unreleased.5 (Minecraft 26.3 Notice Board interaction polish)

- The Guild Notice Post consumes its opening click without a hand swing, so closing its UI no longer reveals an unnecessary swing animation.

## 2.4.0-unreleased.4 (Minecraft 26.3 Notice Board preview fix)

- Registered the new `noticejourney` admin previews under `/vq admin uitest` as documented. In `.3` they were inadvertently siblings of `uitest`, so the documented commands were rejected. The UI and gameplay behavior are unchanged.
- Added a Brigadier tree regression test for all preview states and the existing Notice Board preview branch.

## 2.4.0-unreleased.3 (Minecraft 26.3 Notice Board UX candidate)

- The Guild Notice Post now opens a village journey page for the first favor, three-villager welcome, and local stories. Story acceptance, Shared Table decisions, progress, and final bundle delivery are available through the board UI; registered villages also offer the existing request page as a second tab. Gameplay requirements and saved progression are unchanged.
- Added read-only `/vq admin uitest noticejourney` previews for welcome, greeting, story stages, all five local story layouts, and a connected board with its request tab. The preview does not change quest or world state.
- Reused the existing painted board, card, and Story icon art with a warmer story layout and localized the new controls in English, German, and Spanish. This is a focused 26.3 UX change; the 26.2 maintenance line has not been changed.

## 2.4.0-unreleased.2 (Minecraft 26.3 candidate)

- Corrected the Quest Tracker welcome and Journal hints in English, German, and Spanish to describe its configurable screen position. The default remains top-left.

## 2.4.0-unreleased.1 (Minecraft 26.3 port candidate)

- Ported the published 2.4.0 source from Minecraft 26.2 to Minecraft 26.3 with Fabric Loader 0.19.5, Loom 1.17.21, and Fabric API 0.161.0+26.3; Java 25 and Gradle 9.6.0 remain unchanged.
- Adapted SDL-backed key and mouse input, block piston reactions, server-only reward drops, NPC swings, structure template and structure-start APIs, recipe lookup and unlocks, client rendering types and rotations, and the brewed-potion Mixin descriptor.
- Preserved the Stable 2.4.0 gameplay rules, resource keys, and save-facing IDs. This candidate is unreleased pending runtime and existing-world port audit.

## 2.4.0

Release date: 2026-09-22

Village Quest 2.4 turns the Living Village Network into a longer-term village and guild adventure: meet villages personally, help them develop their own identity, connect them through commissions and projects, record their history, and eventually bring the network together through The Bells of Concord.

### New features

- Added a smoother new-player journey with a simple first-day quest choice, a welcome assignment, and Village Contacts. A village can now become personally known without immediately consuming one of your Trade Route slots.
- Added physical Guild Corners to villages, including Generic and Desert styles. Their Guild Notice Posts provide local guidance and lead players toward available village work. Existing developed villages can also be retrofitted.
- Added five new village-identity stories:
    - The Shared Table â€“ Granary
    - Sparks for the Road â€“ Forge
    - The Long Drive â€“ Pasture
    - Lanterns in Bloom â€“ Apiary
    - Ink Between Villages â€“ Archive
- Added 10 Cross-Village Commissions, covering every pairing of the five village identities. Each pairing has its own objective instead of using the same generic delivery format.
- Added Guest Commissions for guild play. Eligible commissions can temporarily use matching villages from another guild memberâ€™s network without creating a permanent extra Trade Route or consuming another route slot.
- Expanded the Chronicle, keeping personal village history separate from guild-wide accomplishments.
- Added shared Guild Projects, allowing guild members to contribute together while preserving personal, exactly-once rewards for participating players.
- Added the new 2.4 finale, The Bells of Concord. It becomes available after completing three local stories, three Cross-Village Commissions, and connecting three villages. Completing every village identity and all ten pairings remains optional mastery.
- Added new visible prestige rewards including Story Memories, Commission Seals, the Guild Waymarker, Atlas Illustration, titles, the Concord Plaque, and Guild Standard. These rewards focus on history and prestige rather than power creep.
- Expanded `/vq town`, Questmaster, Journal, Guild Notice Post, and progression guidance in English, German, and Spanish.

### Bug fixes and improvements

- Reworked land-route navigation to follow surveyed X/Y/Z elevation, allowing caravans to better follow tunnels, bridges, underpasses, stairs, and elevated player-built routes while keeping horizontal distance for trade income and Guild rewards. Existing legacy routes and ferry travel remain compatible.
- Added explicit Peaceful alternatives for combat-dependent stories, Pilgrim work, and caravan encounters. Changing difficulty only resets incompatible current objective progress instead of completed chapters.
- Improved Night Bells so its threatened Story Village remains consistent across difficulty changes and shared party progression.
- Hardened caravan incidents, owner-only event completion, Route Map actions, route world/dimension handling, and Wayshrine identity across dimensions.
- Improved support for large and modded villages without force-loading distant chunks.
- Guild invitations now expire after seven days, including safe migration for existing invitations.
- Existing 2.3.1 saves, village history, earned rewards, routes, and progression remain compatible with 2.4.0.


## 2.4.0-unreleased.25

Build date: 2026-09-22

### Focused audit stabilization

- Separated physical 3D traversal distance from horizontal economy distance. Trade Guild route displays and contract reward multipliers now use economy distance; navigation retains traversal distance.
- Kept Night Bells Story Village identity across difficulty changes. Party members use one persistent shared village binding, including on join and reconnect; existing personal `.24` bindings migrate to the party session on load.
- Increased the full Route Map mutation debounce to ten server ticks, limiting repeated Pause/Resume cleanup work while retaining the separate four-tick minimap control.
- Added focused regressions for vertical route rewards, mode-switch identity, shared party persistence and Route Map packet spam. Real Minecraft and two-player QA remain required before the final RC audit.

### Verification

- Fresh Java 25 `--no-parallel clean test build sourcesJar --rerun-tasks`: 306 tests in 77 suites, no failures, errors or skips. Both resource validators confirm 2535 matching EN/DE/ES keys; `git diff --check` reports no content errors.
- Runtime (`8,579,874` bytes, SHA-256 `0B74670F79AC47D7F3E983846C85CE1DF69FA84785DAACB1F626947C2AF0DA07`) and Sources (`7,482,688` bytes, SHA-256 `3F5AB7A79E4FBBA24BCF4EB1803E1F9C0FCF32A8C0A7BA57E58B5C5892E1935F`) embed `2.4.0-unreleased.25`, both required licenses and exactly two Guild Corner presets.
- Interactive Minecraft, difficulty, route-geometry and two-player QA were not run. The candidate remains `NOT READY FOR FINAL RC AUDIT` until those checks pass.


## 2.4.0-unreleased.24

Build date: 2026-09-22

### Final audit stabilization

- Bound mutating Route Map actions to a live server-side map session and limited repeated actions. Stale map viewers are removed; regular minimap controls remain available with their own short debounce.
- Applied physical 3D traversal distance to Route Geometry v2 land segments, progress, lookahead and survey sampling while retaining horizontal legacy, ferry and economy distances.
- Closed same-coordinate cross-dimension Wayshrine owner, rename and charge-confirmation aliases by checking dimension, coordinates and shrine identity.
- Bound Peaceful Night Bells actions and final completion to a persistent Story Village and its full structure footprint, including large or irregular village districts.
- Treated villages with unloaded districts and no currently visible Villager as unknown and retryable, rather than definitively abandoned, without loading extra chunks.
- Added persisted seven-day Guild invite expiry and periodic stale-invite cleanup. Existing timestamp-free invitations receive a full grace period on migration; accepted users still join as Members.
- Added focused regressions for the changed session, geometry, village, shrine, story and invitation decisions. Real Minecraft and two-player QA remain required before the final RC audit.

### Verification

- Fresh Java 25 `clean test build sourcesJar --rerun-tasks`: 301 tests in 75 suites, no failures, errors or skips. Both resource validators confirm 2535 matching EN/DE/ES keys; `git diff --check` reports no content errors.
- Runtime (`8,578,496` bytes, SHA-256 `38E7EB9CD7C4E69BAC24A47EF02B110092D2FB1FDB1D24193D9F47F2E006E0E4`) and Sources (`7,481,928` bytes, SHA-256 `914DE376AC5DF92A15BCE8CC045A15F5FF036B86233693AFDEBBF2D67C49BC7F`) embed `2.4.0-unreleased.24`, both required licenses and exactly two Guild Corner presets.
- Interactive Minecraft, difficulty, route-geometry and two-player QA were not run. The candidate is not ready for the final RC audit or Stable until those checks pass.


## 2.4.0-unreleased.23

Build date: 2026-09-21

### RC blocker fixes

- Replaced world-day incident expiry with a persisted two-playable-day owner-online clock. Disconnects and other dimensions pause the clock, including across save/reload; timeout still fails an unresolved incident while the owner is playing in the Overworld.
- False Distress combat remains owner-qualified. Helpers can fight attackers, but a helper's final kill leaves a persisted cleared state that only the owner can finish by interacting with the caravan. A Peaceful progress value of two does not count as combat clearance.
- Routed map actions through the canonical Overworld and rejected route/survey/cleanup mutations when the actor is in another dimension. Finishing a survey after using a portal now preserves its draft; registration cannot reinterpret Nether or End coordinates as an Overworld village.
- Added regression coverage for incident timing, owner-only ambush resolution, route clock/index persistence, and the authoritative-world decision. Real Minecraft and two-player runtime QA remain required before RC audit or Stable.

### Verification

- Fresh Java 25 `clean test build sourcesJar --rerun-tasks`: 278 tests in 73 suites, no failures, errors, or skips. Both resource validators confirm 2534 matching EN/DE/ES keys; `git diff --check` reports no content errors.
- Runtime (`8,568,580` bytes, SHA-256 `EF57FF2598407FC49D604A667FBBD660FB76F01FF1D3937A6A1038123439B2C8`) and Sources (`7,477,704` bytes, SHA-256 `0335DEB9B272714056159957428FFB15BE086038FBD0B1DBA245C2EFED565BD7`) embed `2.4.0-unreleased.23`, both required licenses and exactly two Guild Corner presets.
- Runtime QA was not run. This is not ready for RC audit or Stable until real-world and two-player checks pass.

## 2.4.0-unreleased.22

Build date: 2026-09-17

### Combat preservation and Peaceful progression

- Preserved the authored Combat objectives and counts while adding explicit, persistent Peaceful alternatives for `Night Bells`, Pilgrim combat expeditions, `Shadows on the Trade Road`, `The Empty Caravan`, and route False Distress emergencies. Difficulty changes reset only incompatible in-progress objective state and party sharing follows the active objective mode.
- Added restart-safe encounter cleanup, direct UUID entity lookup, shared Daily/Weekly cancellation cleanup, explicit GuildTown Commission abandonment, and defensive sanitization for malformed story and Commission state.

### Caravan route geometry v2

- New surveys store bounded three-dimensional route anchors and a physical Homestead elevation while legacy X/Z routes remain readable and upgrade only through re-survey.
- Materialization, navigation, recovery, incidents, road checks, map/Wayfinder targets, local lookahead, narrow-road formation, and endpoint handling now share the Y-aware route geometry. Observed stuck caravans pause virtual drift; offline incidents do not start or fail unseen, and event progress/rewards remain owner-only.
- Offline route work is bounded and round-robin, paused cleanup is transition-based, and orphan sweeps use a reduced cadence without weakening crash recovery.

### Spatial, placement, and economy hardening

- Village bonds, Wayshrines, decorations, Contacts, removal, ownership, travel, and network views distinguish dimensions; legacy dimensionless state remains Overworld-compatible. Questmaster spawning uses the player's current server level.
- Guild Corner and wilderness placement share a generic sturdy-surface policy. Large or sparse villages validate only bounded loaded candidate footprints and retry naturally without force-loading the complete village.
- Festival and Guild Ceremony minimum bonuses remain below their purchase prices across all three guaranteed charges, restoring their intended currency-sink invariant.

### Verification

- The fresh Java 25 `clean test build sourcesJar --rerun-tasks` passes with `273` tests in `72` suites and no failures, errors, or skipped tests. Both resource validators confirm `2534` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,567,232` bytes, SHA-256 `E9390C7A9331A0B22E5FDC604175FB6CE93F47B18A51B64B5562DA8A1D17B945`) and Sources (`7,476,721` bytes, SHA-256 `BA7151D151B4710672DA861BC97AA15D0027D7CEB5E641D9EEB17BF37865AB07`) embed `2.4.0-unreleased.22`, all required license files, and exactly the two intentional Guild Corner presets.
- Interactive Minecraft, real CTOV, tunnel/bridge/underpass/switchback, and two-client runtime acceptance remain explicit Before Stable checks; this build is an audit candidate, not a Stable promotion.

## 2.4.0-unreleased.21

Build date: 2026-09-16

### Final RC hardening

- Corrected the active release documentation to the intentional, complete two-preset Guild Corner strategy. `generic.nbt` serves Generic, Plains, Savanna, Taiga, Snowy, Jungle, Swamp and Cherry; `desert.nbt` serves Desert and Badlands. Seven additional biome-specific files are neither expected nor a Stable blocker.
- Raised the Contact-only Notice Post regression to a server-free public block boundary. The executable path now starts at `GuildNoticePostBlock.useWithoutItem(...)`, traverses `VillageBondService`, `VillageNoticeBoardService`, `GuildTownService` and the production resolver, and verifies that Welcome plus a Contact-only village reaches the local story without route, freight, slot or network-owned player-state mutation. The live Contact-only interaction uses the same decision seam.
- Added route-index compaction coverage for active Commissions. Removing route index `0` from two routes compacts the survivor to index `0`, pauses the Commission through the production revalidation/progress path, preserves progress and both owner-qualified Village identities, and cannot retarget or recreate route/freight/slot state.

### Verification

- The frozen source contains `228` `@Test` methods in `58` test classes. The fresh Java 25 `test build --rerun-tasks` reports `228` tests in `58` suites with no failures, errors or skipped tests.
- Both the repository-root and self-contained 26.2 resource validators confirm `2511` matching EN/DE/ES keys with placeholder parity. `git diff --check` reports no content errors.
- Runtime (`8,526,758` bytes, SHA-256 `F19A5E8C347DE944ED88CA05B51E01B8FDB3889F6A58B6C431264AD5C138A8D9`) and Sources (`7,455,397` bytes, SHA-256 `DE687E6E1D3E21725024C2A23FEB13CBFB1394CA6788B70EA819D1742E334883`) embed `2.4.0-unreleased.21`. Minecraft was not started.

## 2.4.0-unreleased.20

Build date: 2026-09-16

### RC hardening

- Corrected the Guild Corner outer fallback for the real `7 x 4 x 6` presets. Candidate centers are now derived from the lower and upper extents of the rotated horizontal footprint, guaranteeing exactly one untouched block between the village bounds and the Corner on north, east, south and west sides, including even-sized axes.
- Replaced the Notice Post source-string chain assertion with an executable production-decision regression. Welcome plus a Contact-only village reaches the correct local GuildTown story while the complete route/freight/slot/network-owned player state remains unchanged; registered destinations remain route-authoritative and cannot silently downgrade to a Contact.
- Extracted the persistent route-removal operation used by the live server action and routed Commission progress through a deterministic revalidation core. Removing either required route now pauses the Commission on its next real progress attempt without losing progress or owner-qualified identities, creating or retargeting routes, or mutating surviving freight/slot state; restoring the same connection resumes from the retained progress.
- Made Homestead Trade Post proximity dimension-aware. A stored Overworld yard can no longer trigger the Homestead Notice Post teaser at matching X/Z coordinates in the Nether or another dimension.
- Added a self-contained `tools/validate_resources.py` to the 26.2 source/audit package. It retains the documented `--line 26.2` invocation and validates JSON, duplicate keys, EN/DE/ES key parity, placeholder parity and statically referenced translation keys without relying on repository-parent files.

### Verification

- The source contains `227` `@Test` methods in `58` test classes. The fresh Java 25 `test build --rerun-tasks` reports `227` tests in `58` suites with no failures, errors or skipped tests.
- Both the repository-root and self-contained 26.2 resource validators confirm `2511` matching EN/DE/ES keys with placeholder parity. `git diff --check` reports no content errors.
- Runtime (`8,524,643` bytes, SHA-256 `48F519041603BED79A25C5AF0BD453176F45966AAEDB3B18019A327240C6BBBB`) and Sources (`7,454,998` bytes, SHA-256 `23905FFD0F2DDFDABE8F488FAEFEA8DC73F83DECC764C715B7DA780D6BE50CEB`) embed `2.4.0-unreleased.20`. Minecraft was not started.

## 2.4.0-unreleased.19

Build date: 2026-09-16

### Village-integrated Guild Corner placement

- Changed Guild Corner site ordering to a bounded hybrid search: up to 25 evenly distributed interior village positions are validated center-out first; only when none is safe does placement try the existing 28-position outer ring.
- Moved the outer fallback from four blocks to one block beyond the detected village footprint, keeping a small separation while placing the Corner as close as possible.
- Rotated all authored preset placements by 180 degrees relative to the previous candidate directions. The complete Corner now presents its visible front toward the village from north, east, south and west sites instead of facing away.
- Preserved every existing terrain, structure, block-entity, human-trace, world-border, build-height, network-anchor, loaded-chunk and rollback guard. Interior placement cannot overwrite a house or force an unsafe site merely because it is preferred.
- Added deterministic regressions for interior-first ordering, bounded candidate count, nearest outside fallback, all four corrected outer directions and inward-facing interior candidates.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `208` tests in `53` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,511,891` bytes, SHA-256 `A530E9BD627960BAF4D4DE3FB433ABD6196FC5EA0E2DB9BD5B39961173A15D59`) and Sources (`7,450,116` bytes, SHA-256 `18B7A511B4AA2BCD10D98E1760925A33C086B4E7DDDFADA4ED0D89A1AD0ABE07`) embed `2.4.0-unreleased.19`. Existing generated or deliberately removed Corners remain untouched; final in-world interior/fallback placement and four-direction visual acceptance remain maintainer QA.

## 2.4.0-unreleased.18

Build date: 2026-09-16

### Guild Corner presets and authoritative Notice Post targeting

- Integrated the maintainer-authored `generic.nbt` and `desert.nbt` Guild Corner structures. Desert/Badlands villages use the Desert resource; every other classified biome style shares Generic while retaining its own persisted style identity for future authored variants.
- Locked Guild Corner local layer `Y=0` to the highest natural surface block (`HeightmapTop - 1`), matching the sunk Wayshrine-ruin convention instead of raising the build one block above terrain. Missing or invalid required presets still fail before reservation or world mutation.
- Moved the virtual `3 x 2` Notice Post pick correction to the authoritative `LocalPlayer.raycastHitResult()` return path. It now uses the exact camera entity and partial-tick ray Vanilla used before Minecraft derives F3, outline, interaction and breaking targets.
- Added regressions for the reported north-facing corner ray, the client raycast hook, Generic/Desert resource routing, exact release-preset contents, NBT contract validation and surface-replacement height including negative world coordinates.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `206` tests in `53` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,509,080` bytes, SHA-256 `93DEA3C25A73D51D4A64D9F159CA0FBE0537FD02E8538DD28B8D1BDF74A96ABB`) and Sources (`7,449,280` bytes, SHA-256 `27008A0C36E0A02850DB769EF3F3A99C3B1B972D89FDE36C01DB4A1D82C361AF`) embed `2.4.0-unreleased.18`; the Runtime contains both authored Guild Corner presets and the authoritative LocalPlayer pick mixin. Final in-world edge targeting, rotation and terrain placement remain maintainer QA.

## 2.4.0-unreleased.17

Build date: 2026-09-16

### Full Guild Notice Post targeting

- Corrected Minecraft's single-cell ray picking for the virtual `3 x 2` Guild Notice Post. Looking at any visible side or upper section now resolves to the authoritative center root, so the complete board receives the block outline, F3 block information, interaction and breaking target instead of exposing blocks behind its overhang.
- Kept the existing one-block save representation, six-cell placement protection, blockstate rotations and Guild Corner structure contract unchanged. No helper blocks, migration or additional saved state were introduced.
- Preserved normal foreground priority: a genuinely closer Vanilla block or entity remains targeted. Corrected overhang hits use the real visual distance for priority and a root-local packet position for server-safe interaction.
- Added regressions covering all six visual cells in every horizontal orientation, server-safe overhang hit coordinates and closer-background/foreground priority.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `200` tests in `53` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,505,348` bytes, SHA-256 `63C9BD438E42A4F8268360FC89A29273BB1BC1E9E9DECD3C7B35FF6DCB489F86`) and Sources (`7,446,129` bytes, SHA-256 `A254AD1058AFBD383CFC1AFD1D33A7B911B2D91C4E03316F779B5C5D73528437`) embed `2.4.0-unreleased.17` and contain the targeting helper plus client pick mixin. Minecraft was not started; final in-world edge-target acceptance remains maintainer QA.

## 2.4.0-unreleased.16

Build date: 2026-09-16

### Guild Notice Post cohesive Vanilla-village redesign

- Removed the Guild Notice Post's copper/metal material slot entirely. Outer posts now use Vanilla Stripped Dark Oak Log with matching end grain, the backing and projecting upper/lower caps use Vanilla Dark Oak Planks, and the two low feet use Vanilla Stone Bricks for a grounded village-built base.
- Retained the established compact `3 x 2` silhouette and four-notice composition while replacing the front artwork's metallic perimeter with a restrained dark-oak frame. The replacement remains fully opaque at `192 x 128`; no additional texture file, block, item, variant, model parent or gameplay system was added.
- Updated the material regression to require the exact Dark Oak/Stone Brick palette and reject the former metal slot. Existing footprint, placement protection, interaction logic and blockstate rotations remain unchanged.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `198` tests in `53` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,500,366` bytes, SHA-256 `5975B141F778C8B75DB32B356813169EBC06A2B03E43415DB0769C1488D2C3BA`) and Sources (`7,444,077` bytes, SHA-256 `9D654E47BB5AF8D1186D9B5C080D0F4482428274EBBADD1C1883CEA8E3491A14`) embed `2.4.0-unreleased.16`; `.15` and Stable artifacts remain unchanged. Minecraft was not started; final in-world visual acceptance remains maintainer QA.

## 2.4.0-unreleased.15

Build date: 2026-09-16

### Guild Notice Post exposed-copper trim

- Changed the Guild Notice Post's metal surfaces from Vanilla Weathered Copper to Vanilla Exposed Copper. The fully opaque parchment front, spruce construction, `3 x 2` geometry, UV density and placement protection remain unchanged.
- Updated the structural material regression to require the selected Exposed Copper texture.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `198` tests in `53` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,509,500` bytes, SHA-256 `27598835F7AD8D16EC9AC8853D0B43612911E51C79525893F5EE39C4A53669E8`) and Sources (`7,453,212` bytes, SHA-256 `7607D472FB83217FFF1E56D05E760D5E9EBF1C8AF0410FE2F3C105E44C798293`) embed `2.4.0-unreleased.15`; `.14` and Stable artifacts remain unchanged. Minecraft was not started; final in-world visual acceptance remains maintainer QA.

## 2.4.0-unreleased.14

Build date: 2026-09-16

### Guild Notice Post opacity and trim correction

- Flattened the generated `192 x 128` notice-board face to fully opaque ARGB. All `24,576` pixels now use alpha `255`, so the board can no longer expose the world through its timber or parchment artwork.
- Replaced the visually dominant Vanilla gold-block trim with the more restrained Vanilla weathered-copper texture. Spruce structure, parchment layout, `3 x 2` geometry, UV density, placement protection and interaction behavior remain unchanged.
- Added an image-level regression that scans every front-texture pixel for full opacity and updated the structural material contract to require weathered copper.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `198` tests in `53` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,509,503` bytes, SHA-256 `C723DEBFA2F9850AEB327E90E89900AF3E0E9058AB91DF3ADC94E6BB248F096E`) and Sources (`7,453,214` bytes, SHA-256 `912110CCF6DACA98CC2CD0868DE7DC7B079384DD44A94B5C9B20463F64FB0477`) embed `2.4.0-unreleased.14`; `.13` and Stable artifacts remain unchanged. Minecraft was not started; final in-world visual acceptance remains maintainer QA.

## 2.4.0-unreleased.13

Build date: 2026-09-16

### Guild Notice Post vanilla-material pass

- Rebuilt the structural material mapping around Vanilla Minecraft textures: spruce logs and proper spruce end grain for the posts, spruce planks for timber surfaces, and restrained gold-block metal on exposed trim surfaces. The custom shrine-brass texture is no longer used by this block.
- Split the oversized rear panel, posts, and horizontal rails into texture-sized model sections. Every structural face now keeps one Vanilla texture pixel per model unit instead of stretching one `16 x 16` tile over surfaces as large as `44 x 23`.
- Replaced the crowded front collage with a cleaner `192 x 128` pixel-art board face: exactly four simple parchment notices, generous dark-spruce negative space, sparse abstract ink marks, and no readable text or central route map.
- Added model regressions that require the intended Vanilla material references and verify one-to-one UV density for every structural face. The existing `3 x 2` footprint, protected overhang, collision shape, interaction path, and front-texture dimensions remain unchanged.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `197` tests in `53` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,520,059` bytes, SHA-256 `9BEA36AD92BDF5722862DB0965D98CD25F15544D65BC9F7845C3C9189A78738D`) and Sources (`7,463,771` bytes, SHA-256 `4A462265046F57906CC38BC76DD4A099263BB9A367D1B49FEA0A91133028B8A2`) embed `2.4.0-unreleased.13`; `.12` and Stable artifacts remain unchanged. Minecraft was not started; final in-world visual acceptance remains maintainer QA.

## 2.4.0-unreleased.12

Build date: 2026-09-16

### Guild Notice Post footprint and presentation fix

- The Guild Notice Post is now a deliberate `3 x 2` world model anchored in the lower center cell. Placement validates all six visual cells, and the shared `BlockItem.place` entrypoint rejects later block placement anywhere inside the five overhanging cells. Existing placed boards gain the protection without a save migration, and pistons can no longer move the single authoritative root away from its virtual footprint.
- Replaced the square board face with a purpose-built `192 x 128` three-to-two pixel-art texture that retains the parchment, route-map, wax-seal, dark timber and brass visual language while using the wider surface intentionally instead of stretching the old square art.
- Added regressions for every orientation's exact six-cell footprint, overhang rejection, the placement-entrypoint hook, and the texture's exact `3:2` dimensions. The Guild Corner authoring guide now records the required open `3 x 2` volume around its single Notice Post root.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `195` tests in `53` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,519,423` bytes, SHA-256 `B20940C67FF8E272CFBC32089CE0AD2DB68493E72DC207ECC66F534EC006315D`) and Sources (`7,463,135` bytes, SHA-256 `50ABEB6FD72FD03ECE38345716FCF787F0E3E9A18A49E8BC99175EB72D6AF5A0`) embed `2.4.0-unreleased.12`; `.11` and Stable artifacts remain unchanged. Minecraft was not started; final visual placement acceptance remains maintainer QA.

## 2.4.0-unreleased.11

Build date: 2026-09-15

### Release hardening and regression coverage

- GuildTown Story delivery now captures the validated owner-qualified active village before completing the Story. Chronicle completion never reconstructs a missing legacy village key as village `0`; an invalid active identity aborts before item consumption or state completion.
- Added top-level Notice Post call-chain coverage from `GuildNoticePostBlock.useWithoutItem()` through the Bond/Board services into the Contact-aware GuildTown resolver, plus a no-mutation state assertion for contact-only villages.
- Added Commission route-loss lifecycle coverage: authoritative route loss pauses the Commission without changing its owner-qualified identities or accumulated progress, Saveâ†’Reload preserves that state, and restoring the correct connection can resume the same Commission without creating route, freight or slot state.
- Added a hand-authored 2.3.1-format QuestState NBT fixture spanning Daily, Weekly, classic Story, Pilgrim and route/bond data. It verifies one-shot First-Daily migration, preservation of legacy progress, passive initialization of 2.4 state, Contact/Route separation and a second Saveâ†’Reload.
- No final Guild Corner preset exists in the working tree. The exact nine expected paths are documented in `GUILD_CORNER_PRESET_GUIDE.md`; missing/invalid presets still exit before landmark reservation or world mutation. No placeholder structure was created.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `191` tests in `52` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys with placeholder parity, and `git diff --check` reports no content errors.
- Runtime (`8,487,926` bytes, SHA-256 `1A99A720D80FC153B47559E9272E639B9B54D090A4D7AC9ADFF6D33C083DBF62`) and Sources (`7,432,372` bytes, SHA-256 `D5014DC948C120B3F083CFEBC9F1D045C9125BC8DDD786D415BED97889083EBB`) embed `2.4.0-unreleased.11`; `.10` and Stable artifacts remain unchanged. Minecraft and GUI control were not started. The NBT fixture covers the authoritative QuestState payload but not an actual world DataStorage/player file or server-join lifecycle; real block interaction/two-client QA and final authored Guild Corner preset integration remain maintainer work.

## 2.4.0-unreleased.10

Build date: 2026-09-15

### Targeted stability, state-ownership and turn-in UX fix pass

- Normal Questmaster Story clears now remove only classic Story scratch and preserve every `guild_town.*` story value. Active/completed GuildTown stories, progress and completion data therefore survive normal accept, finish and shared-sync lifecycles without a save-format migration.
- Pilgrim lifecycle clears now remove only contract objective counters plus the ready/suppression scratch flags. Prosperity ranks, collection ownership, festival/ceremony charges, statistics/timing, completed-contract history and Daily reroll usage remain owned by their respective systems.
- First-Daily migration now writes a persistent one-shot marker before evaluating a curated set of real pre-2.4 progress indicators. Generic milestone/currency state can no longer misclassify a fresh 2.4 profile after reconnect; legacy migration remains idempotent and still creates no Daily, reward or Welcome completion.
- The real Guild Notice Post path now falls back to the local GuildTown Contact resolver when no registered route exists. Contact-only villages produce dormant/available/local-story feedback without creating route or Living Network state, while registered destinations retain the existing Notice Board delivery UI and route-only action validation.
- Every serverbound Prosperity action is now gated by the authoritative server-side unlock check before dispatch. Route reset now removes only home/route/survey/route-network and active route-contract state, preserving Contacts, Welcome, GuildTown Chronicle/commission data, Prosperity pending data, archive state and permanent Trade Guild completion history; reversing the synthetic shrine fixture still explicitly removes its injected contract count.
- Processing quests now distinguish work targets from their smaller final delivery amounts. Daily Smithing, Smith's Week, Harvest for the Village, Market Road Troubles chapter 2 and Apiarist's Smoker all count the raw material consumed by required ingots, bread, books or honey blocks up front, so following the displayed stages leaves exactly the advertised delivery bundle instead of forcing a hidden repeat grind.
- Accepted Daily, Weekly and Story hand-ins no longer lose their primary Questmaster action while final inventory items are missing. They show an enabled, explicitly labelled Turn In action once work objectives are complete (allowing the existing authoritative server rejection message), or a disabled In Progress action while work remains; shared Story receipts are also reflected when determining UI readiness.
- The earlier Commission identity recovery, guild-disband entitlement retention, joint player/animal Long Drive distance, shared Story receipt, Shared Daily gate, Creative visibility, historical village aliases, Notice Board codec symmetry and furnace/anvil deduplication fixes remain covered and unchanged. The final Guild Corner preset set is still absent; only the unrelated `broken_heartstone_ruin.nbt` is bundled.

### Verification

- Added cross-system state-clear/reset, route-reset ownership, Saveâ†’Reload, fresh reconnect/legacy migration, Contact Notice Post state, serverbound Prosperity authorization, five natural processing-flow arithmetic and Questmaster hand-in presentation regressions.
- The fresh Java 25 `test build --rerun-tasks` passes with `184` tests in `51` suites and no failures, errors or skipped tests. The 26.2 resource validator confirms `2502` matching EN/DE/ES keys, and `git diff --check` reports no content errors.
- Runtime (`8,487,845` bytes, SHA-256 `9C13264E908A731FF19140C25BCDAC6482332D6E03B7463D39758F35BF1EB13F`) and Sources (`7,432,266` bytes, SHA-256 `15266AB4F261F3AA4413D0783EA573C4342BAAD36FC79F11A29CD19D1A149A58`) embed `2.4.0-unreleased.10`; `.9` and Stable artifacts remain unchanged. Minecraft and GUI control were not started. Real two-client/reconnect/Notice-Post/turn-in gameplay QA and final authored Guild Corner preset integration remain maintainer work.

## 2.4.0-unreleased.9

Build date: 2026-09-14

### Targeted external-audit fix pass

- Local GuildTown stories now resolve either a real connected Trade Route or a personal Village Contact through a dedicated historical-story resolver. Contact-only villages can start, progress, finish, and write Chronicle history without entering the connected-network resolver or creating route, freight, income, caravan, or slot state; connected routes retain their live recovery/preventive condition.
- Clearly established pre-2.4 profiles now idempotently migrate past only the new First-Daily gate during load/join. The migration creates no Daily, reward, or Welcome completion, while genuinely fresh/intro-active players remain on the curated choice and cannot inherit or join a party Shared Daily until that first step is complete.
- Shared Story item turn-ins now freeze the synchronized participant set when requirements are first consumed. A chapter-scoped receipt persists in both the party session and each eligible player's story state, bypasses both repeated item-completeness and consume gates after reconnect, rejects late/stale offers, and clears with normal chapter progress.
- The `.7` Commission identity recovery, guild-disband personal entitlement retention, and joint player/animal Long Drive distance rules remain intact. The required final Guild Corner style presets are still absent; only the unrelated `broken_heartstone_ruin.nbt` is bundled, so no placeholder content was invented.

### Verification

- Added resolver, onboarding migration/load/idempotence/shared-gate, connected-route preservation, Story receipt eligibility/stale-offer/chapter-scope/save-reload, and lifecycle cleanup regressions.
- The fresh Java 25 `test build --rerun-tasks` passes with `167` tests in `45` suites and no failures, errors, or skipped tests. The resource validator confirms `2500` matching EN/DE/ES keys, and `git diff --check` reports no content errors.
- Runtime (`8,481,742` bytes, SHA-256 `6C4B8B2965A9D01D67C8CEBD1959479C9D4D47636AD74A5084CB8575BF616439`) and Sources (`7,429,878` bytes, SHA-256 `3D6EE3DCA9CE9B06141752A814292BEF3706A12F4111C596E87622ECE517FC26`) embed `2.4.0-unreleased.9`; `.8` and Stable artifacts remain unchanged. Minecraft and GUI control were not started. Real two-client reconnect/gameplay QA and final authored Guild Corner preset integration remain maintainer work.

## 2.4.0-unreleased.8

Build date: 2026-09-14

### External audit correction

- Commission identities now require both complete, explicitly present and world-bounded coordinate pairs. Runtime validation resolves both identities against the named owner's actual registered villages and expected village types; malformed data may recover only through its real stored legacy indices, otherwise active progress pauses instead of retargeting `(0,0)` or another village.
- Disbanding a guild now removes only its active shared project and guild Chronicle. Already earned shared-project rewards remain personal, persistent exactly-once entitlements and can still be claimed after the guild no longer exists; only complete admin reset removes them.
- `The Long Drive` now persists player start/last baselines alongside each selected animal and accumulates only `min(animal segment, player segment)` while the player remains nearby. Animal movement without matching player travel therefore grants no escort distance, including across save/reload.
- The missing Guild Corner preset set remains an explicit release-content task rather than a code regression: the placement engine intentionally stays passive without `data/village-quest/structure/guild_corner/<style>.nbt`; `broken_heartstone_ruin.nbt` belongs to the separate shrine story.

### Verification

- Added regression coverage for missing/out-of-range identity coordinates, zero-coordinate presence, disband-to-save/reload claim retention, complete-reset entitlement removal, and joint player/animal escort distance.
- The fresh Java 25 `test build --rerun-tasks` passes with `159` tests in `44` suites and no failures, errors, or skipped tests. The resource validator confirms `2500` matching EN/DE/ES keys, and `git diff --check` reports no content errors.
- Runtime (`8,476,483` bytes, SHA-256 `94D799A8043619F3521C006DF4DE37BDB6E3482449F2F21F7EED8DEB22492B22`) and Sources (`7,427,713` bytes, SHA-256 `172964EDBE86821A8F347C2345C2A6699A4F15363491FA57340B43627D87B082`) embed `2.4.0-unreleased.8`; `.7` and Stable artifacts remain unchanged. The final static pass found no further confirmed defect in the three affected lifecycle paths. Minecraft and GUI control were not started; real gameplay QA and final authored Guild Corner preset integration remain maintainer work.

## 2.4.0-unreleased.7

Build date: 2026-09-11

### External audit follow-up

- Furnace shift-click tracking now measures the output-slot delta and dispatches only the amount actually transferred, including partial inventory transfers; the normal result-slot hook and fallback remain exactly-once.
- Completed shared-project rewards are visible in `/vq town` with their pending count and a clickable claim action. Entitlements no longer have a lossy 64-entry cap, and all rewardsâ€”including the 65thâ€”survive save/reload until claimed.
- `The Long Drive` now persists each selected animal's start position, last observed position, sample time, proximity state, and accumulated escorted distance. Only continuous, nearby player-and-animal movement counts; disconnect gaps, out-of-range movement, and teleport-sized jumps rebase without granting distance.
- Guest commission access is revalidated for every progress hook, animal contact, route arrival, resume, and delivery. Lost same-guild access pauses active work and cannot use or complete the former owner's network; rejoining permits an explicit resume.
- New commissions persist both stable owner-qualified village identities and the real owner-side legacy indices. Identity-only data uses no invented `0/1` fallback, so malformed identity data fails safely instead of retargeting arbitrary villages.
- Guild Corner validation now rejects palette block states whose block type owns a block entity even when the structure contains no `nbt` tag. Structure Voids preserve the matching local surface column across an allowed one-block slope, including Dirt Paths.
- Modified-terrain safety history no longer evicts the oldest chunk at the former 32,768-entry boundary. Exact marks migrate losslessly into compact persistent `32 x 32` chunk-region bitmaps and remain authoritative for future automatic Guild Corner placement.

### Verification

- Added focused regression coverage for partial furnace transfers, visible clickable pending claims, the 64-to-65 entitlement boundary, Long Drive distance/proximity/reload/disconnect recovery, block-entity palette states without NBT, sloped Structure Void path preservation, post-accept guest access, identity/legacy-index fallback, and durable compact terrain-history migration.
- The fresh Java 25 `test build --rerun-tasks` passes with `157` tests in `44` suites and no failures, errors, or skipped tests. The resource validator confirms `2500` matching EN/DE/ES keys, and `git diff --check` reports no content errors.
- Runtime (`8,474,821` bytes, SHA-256 `A36C24C494CFBCE396E7955A6629D4D636F2FF6E1A363CCE486AEC345E6DC018`) and Sources (`7,426,451` bytes, SHA-256 `95A3A51415E286399BD6F88520CC3E35C7E9BFC2B2F06B14921777A0BAE18455`) embed `2.4.0-unreleased.7`; `.6` and Stable artifacts remain unchanged. The final static audit found no further confirmed defect in the nine affected paths. Minecraft and GUI control were not started; real gameplay QA and final preset integration remain maintainer work.

## 2.4.0-unreleased.6

Build date: 2026-09-11

### 2.4 state, ownership and lifecycle audit closure

- Complete reset now clears delayed harvest verification, quest-sound cooldowns, and every Guild Town shared project, claim entitlement, and shared Chronicle entry. Disbanding a final-member guild also removes its shared state.
- Shared-project completion immediately releases the guild's active slot and creates separate persistent exactly-once reward entitlements for recorded contributors. Schema-1 completed projects migrate into those detached claims, while malformed and future schemas fail safely.
- Guild and party NBT loaders now rebuild one canonical membership graph, reject duplicate guild/party IDs and cross-memberships, normalize leadership, sanitize secondary party session maps, and never dereference a missing role. Guild and Living Village renown loads clamp to the supported maximum and additions saturate through `long` arithmetic.
- Guest commissions persist owner-qualified village coordinates instead of interpreting another player's raw village indices. Actions and delivery require the selected Overworld village pair, while route arrivals carry their exact destination and advance only a matching pair; `.5` active commissions lazily migrate from the owner's legacy indices.
- `The Long Drive` now selects two or three persistent animal UUIDs near the pasture and completes when at least two remain close to the player across a 32-block escort. Selection survives save/reload and disconnect, `/vq town story recover` safely restarts a lost escort, and all temporary animal state is removed at READY.
- The personal Chronicle now stores ordered sequence/time records with stable owner-qualified village identities and is readable through `/vq town chronicle`. Historical story/commission milestones use a separate permanent category from the twelve-entry ambient cap, and `.5` flag-only history remains visible as legacy entries.
- Concord and full-pairing rewards are visible in town status, and a claimed Concord finale no longer renders a READY claim link. Furnace normal-take and shift-click hooks now share a transaction guard so each physical output dispatches progress exactly once.
- Harvest replacement tracking now includes Wheat Seeds, Beetroot, and Beetroot Seeds consistently with accepted Guild Town targets. Feedback cooldowns clean up on disconnect/reset, and modified-terrain history uses bounded FIFO retention.

### Guild Corner runtime safety

- Every bundled or datapack-overridden template is runtime-validated for `1..16` dimensions, a single north-authored Notice Post, valid palette/coordinates, zero entities, and zero block-entity NBT.
- Structure Void cells may deliberately preserve paths or other existing surface blocks without the surrounding terrain validator rejecting them; hidden block entities remain forbidden.
- Placement checks the complete bounding box against build height and all four world-border corners. The complete footprint is snapshotted immediately before placement and restored whenever placement or final Notice-Post validation fails.

### Verification

- Added regression coverage for detached project entitlements and migration, complete shared reset/disband cleanup, duplicate guild IDs, cross-party memberships, future-schema fallback, saturating renown/progress, stable guest village identities, exact route matching, ordered milestone Chronicle retention, Long Drive reload/recovery/terminal cleanup, bounded terrain history, Guild Corner runtime contract/build bounds/Structure Void/rollback, harvest parity, sound cleanup, and exactly-once furnace normal/shift-click dispatch.
- The fresh Java 25 `test build --rerun-tasks` passes with `147` tests in `43` suites and no failures, errors, or skipped tests. The resource validator confirms `2499` matching EN/DE/ES keys, and `git diff --check` reports no content errors.
- Runtime (`8,467,122` bytes, SHA-256 `CB7844FCB431C81D8987C6C252FCEC8B8B2E8C8D3DE0DF6B7A668A41B94AD261`) and Sources (`7,423,095` bytes, SHA-256 `1F995E96698EDC894BD55D97BEC8AE733418D73B3F0328165B202693EC9FDFE6`) embed `2.4.0-unreleased.6`; `.5` and Stable artifacts remain unchanged.
- The independent post-fix audit found no remaining code-level release blocker in the 2.4 scope. Minecraft was not launched; real two-client/reconnect gameplay QA and final authored Guild Corner preset integration remain maintainer acceptance work, and the build stays Unreleased.

## 2.4.0-unreleased.5

Build date: 2026-09-10

### Complete preset-independent Guild Town progression

- Added all five identity-specific local stories: `The Shared Table`, `Sparks for the Road`, `The Long Drive`, `Lanterns in Bloom`, and `Ink Between Villages`. Each stores its preventive or recovery variant, remains personal and reconnect-safe, supports lossless pause/resume, requires local action near its assigned village, and awards a distinct placeable memory without adding power creep.
- Added all ten unordered identity-pair commissions with distinct two-mechanic recipes, explicit final deliveries, named network owners, same-guild guest pairings, unchanged route slots, persistent pause/resume, offline-safe owner route-arrival credit, atomic completion, and exactly-once seals and milestone rewards.
- Added a bounded personal Chronicle per village and a separate versioned guild Chronicle/project SavedData. Shared projects require Leader/Steward acceptance, consume only the available required delivery once, record actual contributors, and let each contributor claim exactly once even after leaving the guild.
- Added `The Bells of Concord` at the exact three-stories, three-commissions, three-connected-villages gate. The five identities and ten pairings remain optional mastery, while the Concord Plaque, Guild Standard, Waymarker, Atlas illustration, title flags, story memories, and commission seals stay visible rather than power-increasing rewards.
- Added concise `/vq town` status, story, commission, shared-project, Concord, and manual retrofit flows. Questmaster, Notice Post, Journal, dormant states, story objectives, commission mechanics, final deliveries, and recovery outcomes now state the next concrete action in EN, DE, and ES.

### Guild Corner and safety closure

- Bound conservative automatic placement to throttled online-player village presence without background scanning or chunk loading. The initial Contact and every later registered Trade Route destination can host its personal local story while the physical Corner remains world-global.
- Added an explicit local retrofit/recovery command for edited existing villages. Generated and player-removed Corners remain terminal, reserved retry sites never relocate, and absent or invalid presets still create no reservation, partial build, crash, or world mutation.
- Added the exact preset authoring and validation guide plus a dynamic contract test for every later supplied NBT: supported style name, `1..16` on every axis, no entities or block entities, and exactly one north-authored Guild Notice Post.
- Counted plant objectives only after a successful `BlockItem.place` result, preventing canceled or invalid clicks from creating terrain history or quest progress.

### Verification

- The fresh Java 25 `test build --rerun-tasks` passes with `123` tests in `38` suites and no failures, errors, or skipped tests. Coverage includes save/reload and reconnect-facing persistence, malformed and absent NBT, terminal/idempotent transitions, multiplayer participant ownership, duplicate delivery/reward protection, Peaceful-safe mechanics, CTOV/equivalent placement policy, existing-world/manual retrofit, removed Corners, paused stories and commissions, exact finale gates, Chronicle separation, and resource integrity.
- The resource validator confirms `2487` matching EN/DE/ES keys, and `git diff --check` reports no content errors. Runtime (`8,445,442` bytes, SHA-256 `FCFF7D298BFAFB736B80C4CF286632FACE0A51DB1811809E5A206D860FF5AB1C`) and Sources (`7,413,917` bytes, SHA-256 `7C0A8D85A1A5732404CD7B0DD2C7690127287BC081D732AD9493F5499ABBDEF3`) contain the representative Guild Town, placement, successful-block hook, language, mixin, and license entries and embed `2.4.0-unreleased.5`.
- No Guild Corner NBT is bundled yet by design. Earlier `.1`â€“`.4`, `2.3.2-unreleased.1`, and Stable `2.3.0`/`2.3.1` artifact pairs remain intact. Minecraft was not launched; final preset integration and maintainer Ingame QA remain open, and the build stays Unreleased.

## 2.4.0-unreleased.4

Build date: 2026-09-09

### Preset-ready Guild Corner placement

- Added a deterministic local-visit candidate search around all four sides of a loaded village footprint. Candidates face the village, account for rotated rectangular presets, and are evaluated without loading remote chunks.
- Added conservative live-world validation for natural surfaces, slope, replaceable build volume, block entities, construction traces, recorded terrain edits, network anchors, village-bond decorations, world-border bounds, and old inhabited village chunks. Edited or established villages remain manual-only instead of being overwritten.
- Connected successful candidates to the world-global reservation lifecycle. Placement is reserved before mutation, verifies that the authored structure contains and places exactly one Guild Notice Post, and then becomes generated; unsafe or incompatible pending records remain recoverable without relocating or duplicating the landmark.
- Preserved bounded delayed retry behavior for reserved footprints whose chunks are temporarily unavailable. Failed or changed sites become explicit manual-recovery records rather than automatic repair plans.
- Added the biome-style preset contract for `generic`, `plains`, `desert`, `savanna`, `taiga`, `snowy`, `jungle`, `swamp`, and `cherry`. Missing presets intentionally create no reservation or terrain changes, so the first Plains prototype can be integrated independently.

### Development scope

- This revision delivers the preset-independent candidate and placement engine for roadmap step 3. No Guild Corner NBT is bundled yet, so actual world generation begins only after the maintainer supplies the first conforming preset. `The Shared Table` remains the next gameplay implementation after that prototype is available.

### Verification

- The fresh Java 25 test/build passes with `108` tests in `34` suites and no failures or skipped tests. The resource validator confirms `2356` matching EN/DE/ES keys. Runtime (`8,386,664` bytes, SHA-256 `5777B94AF40896B25CE6EF15B694DA9FB78B8A8AC8CB368665E1B62ACD41F874`) and Sources (`7,386,335` bytes, SHA-256 `B0415669964FF7BC5ABD514910BF3EBAAB0F4BA43C02DE7ECE6425FEF14C9B58`) plus embedded metadata carry `2.4.0-unreleased.4`; earlier numbered candidates and Stable artifacts remain intact. Minecraft was not launched.

## 2.4.0-unreleased.3

Build date: 2026-09-09

### First-day choice and Village Contact gameplay

- Replaced the first random Daily offer for genuinely new players with three explicit low-friction paths: a shortened wheat-and-bread favor, a shortened wood-and-coal favor, or four sheep greetings with shears. The selected favor remains the same across a missed daily reset, regular players keep the established Daily rotation, and older profiles are not forced back through onboarding.
- Made the Questmaster GUI and compact chat fallback both expose the authoritative three-choice selection. Invalid or stale client entry IDs cannot choose a quest outside the curated introduction.
- Completing that first favor now points the player toward a suitable village with at least three living villagers. Greeting the first resident establishes the persistent personal Village Contact, and greeting three distinct residents completes a short welcome assignment; repeatedly clicking the same villager never advances it.
- Added a personalized, inventory-safe Village Welcome Note keepsake and identity-aware villager reactions without introducing a new currency, route, income source, freight, caravan, or route slot.
- Added step-by-step Journal guidance from the initial choice through the first contact and a preview of the later permanent village landmark. Standalone Contacts are excluded from Living Village Network views until the same village becomes a real registered route destination.
- Kept incomplete first favors and welcome progress save-safe and idempotent, including distinct-villager history, the selected village, and a terminal welcome-completed state.

### Development scope

- This revision completes roadmap step 2: first Daily choice, Journal guidance, gameplay Contact activation, and the welcome assignment. Guild Corner candidate search/world placement and the Granary story remain in the next development step.

### Verification

- The fresh Java 25 test/build passes with `103` tests in `32` suites and no failures or skipped tests. The resource validator confirms `2356` matching EN/DE/ES keys; Runtime and Sources plus embedded metadata carry `2.4.0-unreleased.3`, while Unreleased 1â€“2 and the Stable artifacts remain intact. Minecraft was not launched.

## 2.4.0-unreleased.2

Build date: 2026-09-09

### World-global Guild Corner foundation

- Added a dedicated versioned SavedData layer for world-global Guild Corner landmarks. Each village anchor can own exactly one persistent corner position, facing, biome style, bounded historical footprint, lifecycle status, retry state, and revision without storing any player or guild identity.
- Kept personal Village Contacts independent from the shared landmark. Multiple players can therefore see the same physical corner while retaining separate personal contact, story, bond, and later Chronicle progress.
- Made `pending -> generated -> removedByPlayer` the one-way landmark lifecycle. Revisits cannot move an existing reservation, and generated or deliberately removed corners are never treated as blueprints for automatic repair or regeneration.
- Added bounded delayed placement retries for partially loaded areas. Exhausted automatic attempts remain pending and explicitly recoverable through later manual placement instead of becoming a hidden permanent failure.
- Added a pure local-visit placement policy: safe untouched new villages may be placed automatically, edited/existing villages require explicit placement, unloaded areas wait, and CTOV uses the same loaded footprint-aware safety decision as vanilla villages without background or startup scans.
- Connected player destruction of a recorded generated Guild Notice Post to the terminal `removedByPlayer` landmark state. Ordinary player-built posts remain unaffected because they have no generated landmark record.

### Development scope

- This revision completes the Contact/Ownership/Landmark data contracts and placement decisions. It does not yet search for candidates, place a Guild Corner in the world, activate Contacts through gameplay, or add the welcome quest and Journal UI.

### Verification

- The fresh Java 25 test/build passes with `95` tests in `29` suites and no failures. The resource validator confirms `2337` matching EN/DE/ES keys; Runtime and Sources plus embedded metadata carry `2.4.0-unreleased.2`, while the separate Unreleased 1 artifact pair remains intact. Minecraft was not launched.

## 2.4.0-unreleased.1

Build date: 2026-09-07

### The Guild Comes to Town foundation

- Added the persistent personal Village Contact foundation. A contact remembers an existing village identity at Known bond level without creating income, freight, caravans, route upgrades, or consuming one of the five Trade Route slots.
- Reused the permanent historical village record so a later Trade Route can inherit the same identity instead of creating parallel village data.
- Added idempotency, save/reload, existing-record promotion, route-isolation, and historical-cap regression coverage.

### Development scope

- Recorded the complete 2.4 player journey, Guild Corner ownership rules, five local stories, ten identity-pair commissions, Chronicle boundaries, multiplayer rules, finale, and Granary vertical-slice release gate in the internal roadmap.
- This first revision provides the data contract only. It does not yet expose Village Contacts in gameplay or alter the existing quest, route, Guild Notice Board, or cooldown behavior.

### Verification

- The fresh Java 25 test/build passes with `80` tests in `27` suites and no failures. The resource validator confirms `2337` matching EN/DE/ES keys; both archives and the embedded metadata carry `2.4.0-unreleased.1`. Minecraft was not launched for this foundation pass.

## 2.3.2-unreleased.1

Build date: 2026-09-07

### Bug fixes and improvements

- Added a dedicated `Village Quest` Creative Mode tab containing every current currency, tool, reward, plaque, and construction block. It reuses the existing inventory Journal-book artwork as its icon and also makes those registered items available to recipe viewers such as JEI, which build their default ingredient list from Creative-tab contents.
- Kept the retired Copper Penny, Roadmender's Mallet, Dormant Waystone, and Attuned Waystone compatibility registrations out of the tab and normal recipe-viewer results.
- Added a focused regression test that locks the active tab contents while proving all four compatibility-only items remain excluded.

### Verification

- The fresh Java 25 test/build passes with `75` tests in `25` suites and no failures or skipped tests. The resource validator confirms `2337` matching EN/DE/ES keys; both archives embed `2.3.2-unreleased.1`, and the Runtime contains the creative-tab class plus its reused Journal icon model and texture. Minecraft was not launched for this pass.

## 2.3.1

Release date: 2026-09-04

### New features

- No new gameplay features. This is a focused, save-compatible reliability hotfix for the existing 2.3.0 Living Village Network release.

### Bug fixes and improvements

- Froze Daily and Weekly shared-turn-in eligibility when party inventory requirements are consumed. Previously synced members retain their reconnect-safe completion, while late joiners and stale pre-consumption offers can no longer inherit a free reward.
- Separated the eight active Wayshrine slots from historical village records. A ninth and later connected village now receives its own coordinates, bond, request, and Living Village Network state instead of silently aliasing village index 7; a defensive limit of 1,024 historical records refuses further registration without changing existing data.
- Made the Notice Board payload codec symmetric with one shared maximum of eight offers. The server now announces and serializes exactly the same bounded count the client reads, leaving the following profile field aligned even when an oversized internal list is supplied.

## 2.3.0

Release date: 2026-09-03

### New features

- Added the Living Village Network: permanent Known/Trusted/Allied bonds now coexist with visible, mutable village conditions, identity-specific needs, bounded supply cycles, and three server-authoritative Guild Notice Board solutions.
- Connected the network to need-aware freight, repairable route consequences, careful or bold incident approaches, and renewable Wayshrine energy. Adventure Profiles let servers choose Relaxed, Standard, or Hardened pacing without removing content or creating exclusive rewards.
- Added optional multiplayer guilds with recoverable Leader/Steward/Member roles, shared renown, and one shared network project while keeping story progress, Archive ownership, and unique rewards personal.
- Added five bounded network prestige ranks and a one-time confirmed Steward, Courier, or Wayfarer specialization, plus a complete Journal Network view and the redesigned Guild Atlas, Trust roster, Charter map, and Guild Notice Board.
- Included the complete save-compatible 2.2.1 quality, balance, longevity, and usability pass in this release.

### Bug fixes and improvements

- Made `Shadows on the Trade Road` difficulty-aware, including a completable no-hostile Peaceful path, present-party scaling, and a guaranteed Last Relay fallback.
- Fixed stemless Pumpkin and Melon progress in Autumn Harvest, successful Honey Bottle and Honeycomb tracking, shared Fresh Finery/Woodcutting/Coal Mining profiles, reconnect-safe shared turn-ins, exact-once Anvil Shift-click handling, and explicit specialization confirmation.
- Hardened server authority and validation around Notice Board item removal, route destinations and energy, guild permissions and offline members, schema migration, bounded request generation, and invalid client payloads.
- Reduced large resource and UI code surfaces into focused helpers, stabilized map and Journal rendering, and completed a calmer responsive Notice Board and corrected Atlas icon alignment.
- Removed the obsolete Peace Armor implementation and recipes without deleting unrelated save data, and removed development-only QA fixtures from the Stable command surface.

## 2.3.0-unreleased.16

Build date: 2026-09-03

### Notice Board frame closure and Bond spacing

- Raised the complete illustrated Notice Board interior by four UI pixels so its dark-oak header now begins directly beneath the frame's upper rail instead of exposing a black transparent strip.
- Shifted every interior-bound item, text line, selection underline, detail bar, hover target, and Bond label by the same amount to preserve the `.15` composition exactly.
- Raised the three Bond-state seals and their connector by four UI pixels, creating a clearer visual gap above the footer buttons without changing their state or interaction behavior.

### Verification

- The fresh Java 25 test/build passes with `63` tests in `23` suites. The resource validator confirms `2364` matching EN/DE/ES keys, and both archives embed `2.3.0-unreleased.16`. The maintainer-requested client capture confirms the closed upper frame seam and raised Bond-state seals at the real responsive UI scale; the test world was then saved and the client closed normally.

## 2.3.0-unreleased.15

Build date: 2026-09-03

### Calmer Notice Board and centered Charter markers

- Replaced the prop-heavy Guild Notice Board interior with a quieter Journal-aligned parchment composition: three compact selectors, one clear selected-request field, and a restrained Bond area now establish a single reading order without side furniture competing for attention.
- Realigned every item, count, reward, support value, progress bar, Bond label, hover target, and selection hitbox to the new painted regions. The three Bond seals now sit directly on one code-drawn connector instead of relying on decorative circles inside circles.
- Corrected the Charter marker backing geometry. Its shadow and all three octagonal layers now share the exact emblem center instead of extending farther to the right and bottom; the softer shadow also avoids the previous blocky dark offset.
- Kept the new `400 x 207` RGB inner art at a restrained 128-color visual palette for a compact archive and recorded its ImageGen source and post-processing in the asset log.

### Verification

- The fresh Java 25 test/build passes with `63` tests in `23` suites. The resource validator confirms `2364` matching EN/DE/ES keys, the texture regression confirms the new `400 x 207` non-indexed RGB interior, and both archives embed `2.3.0-unreleased.15`. The maintainer-requested client launch confirmed the final Board composition at the real responsive UI scale; the world was then saved and the client closed normally.

## 2.3.0-unreleased.14

Build date: 2026-09-02

### Notice Board cutout and text alignment

- Removed the generated white/gray transparency matte from every edge of the dedicated Notice Board frame. The title plate, rails, corners, and gems now composite cleanly over dark scenery without a rectangular seam.
- Widened the upper-right wallet backing and shifted its dynamic coin strip into the plate. Moved the village subtitle one pixel down and shortened the delivery bar so its amount remains comfortably inside the detail panel.
- Added a regression check requiring the frame to retain an open transparent interior and contain no bright neutral opaque matte pixels.

### Verification

- The fresh Java 25 test/build passes with `63` tests in `23` suites. The resource validator confirms `2364` matching EN/DE/ES keys; the new matte-seam regression passes, and both archives embed `2.3.0-unreleased.14` with the corrected `17,991`-byte RGBA frame. Minecraft was not launched for this pass.

## 2.3.0-unreleased.13

Build date: 2026-09-02

### Notice Board frame and spacing

- Replaced the shared heavy Atlas surround with a dedicated transparent `416 x 234` Notice Board frame. Its slim oak rails, restrained brass corners, wider title plaque, and clear interior let the illustrated board read as one interface instead of a cabinet squeezed inside a second cabinet.
- Moved the selected commission title and its supporting values fully inside the large detail field. The Bond summary now has its own breathing room above slightly smaller status seals, while the footer sits lower against the new narrow rail.
- Added a resource regression check for the new frame's exact runtime dimensions, true RGBA transparency, and non-indexed color mode.

### Verification

- The fresh Java 25 test/build passes with `63` tests in `23` suites. The resource validator confirms `2364` matching EN/DE/ES keys; the texture regression test confirms the dedicated `416 x 234` non-indexed RGBA frame, and both archives embed `2.3.0-unreleased.13`. Minecraft was not launched for this pass.

## 2.3.0-unreleased.12

Build date: 2026-09-02

### Notice Board visual follow-up

- Re-rendered the simplified Notice Board at its native `400 x 207` detail density instead of the deliberately coarse effective `200 x 104` grid. A restrained 128-color visual palette keeps it Minecraft-like and compact without the oversized 2x2 pixel clusters seen in `.11`.
- Moved the next Bond threshold five UI pixels down from the dark parchment seam into the clear lower panel and adjusted its hover area with it.
- Increased the size and contrast of compact offer counts, village-need context, reward, support, and progress text so secondary information remains readable against the parchment.

### Verification

- The fresh Java 25 test/build passes with `63` tests in `23` suites. The resource validator confirms `2364` matching EN/DE/ES keys; the texture regression test confirms the `400 x 207` non-indexed RGB resource, and both archives embed `2.3.0-unreleased.12`. Minecraft was not launched for this pass.

## 2.3.0-unreleased.11

Build date: 2026-09-02

### Notice Board readability redesign

- Rebuilt the Guild Notice Board around one clear selected commission instead of three equally dense cards. Three compact item selectors now show only the carried/required count; their full title, remaining amount, support, and reward remain available on hover.
- Increased the important text sizes, moved the adventure profile into the village subtitle, reduced repeated labels, and kept one large title, quantity, village need, reward, support value, and delivery bar in the central detail panel.
- Replaced the oversized circles-within-circles Bond path with three standalone server-authoritative status seals on a restrained connector. Only the next threshold remains permanently visible; the full path and perk explanation remain in its hover card.
- Replaced the painted inner board with a calmer Minecraft-style texture using an effective `200 x 104` art grid, a limited visual palette, and crisp two-pixel clusters. The packaged resource remains the required `400 x 207` RGB PNG but falls to roughly `28 KB`.

### Verification

- The fresh Java 25 test/build passes with `63` tests in `23` suites. The resource validator confirms `2364` matching EN/DE/ES keys; the texture regression test confirms the required `400 x 207` non-indexed RGB resource, and both archives embed `2.3.0-unreleased.11`. Minecraft was not launched for this pass.

## 2.3.0-unreleased.10

Build date: 2026-09-01

### Bug fixes and QA clarity

- Raised all five Trust-tab emblems by two UI pixels so their artwork is visually centered inside the round atlas frames.
- Replaced the combined specialization rejection with precise errors for an unknown key, insufficient network rank, or an already permanent choice. The rank-2 requirement remains unchanged.
- Clarified and highlighted that Solo Fix QA cleanup belongs after test 4/4; cleanup intentionally restores the synthetic renown and therefore makes the specialization test unavailable again.

### Verification

- The fresh Java 25 test/build passes with `63` tests in `23` suites. The resource validator confirms `2364` matching EN/DE/ES keys, and both archives embed `2.3.0-unreleased.10`. Minecraft was not launched for this pass.

## 2.3.0-unreleased.9

Build date: 2026-09-01

### Bug fixes

- Fixed the client bootstrap crash introduced by the `.7` Anvil shift-click guard and exposed by the first `.8` manual launch. Its injected runtime contract no longer lives inside the Mixin-owned `de.quest.mixin` package, so transformed Minecraft menu classes may load and implement it normally.
- Added a regression test that keeps runtime contracts referenced by transformed targets outside the configured Mixin package. No quest, save, command, or gameplay behavior changed.

### Verification

- The fresh Java 25 test/build passes with `63` tests in `23` suites. The resource validator confirms `2361` matching EN/DE/ES keys, both archives embed `2.3.0-unreleased.9`, and the runtime JAR contains the contract only as `de.quest.access.ForgingQuickMoveState`. No additional client launch was performed.

## 2.3.0-unreleased.8

Build date: 2026-08-31

### Admin QA

- Replaced the broad Unreleased all-systems test setup with the focused `/vq admin unreleased fixtest [player]` solo fixture for the gameplay-sensitive `.7` fixes. It prepares isolated stemless Pumpkin/Melon blocks, two full and one invalid Honey harvest target, a real Anvil repair/Shift-click diagnostic, and the minimum synthetic renown needed to preview and confirm a specialization.
- Added staged `autumn`, `honey`, and `anvil` helpers because only one Daily can be active at a time, plus marker-only inventory `fill`, Anvil `status`, guide, and `cleanup` helpers. The Anvil phase starts the existing Admin Core Test objective and supplements its idempotent completion flag with an exact real-hook dispatch counter; no objective is incremented artificially.
- The fixture refuses existing party members, accepted/completed or current-progress Dailies, non-Overworld setup, and existing permanent specializations. Cleanup removes only recorded matching blocks, tagged filler, fixture Daily state, and the synthetic renown delta; unrelated inventory and real renown gained during QA remain untouched.
- Removed the old `/vq admin unreleased testsetup`, `guide`, `conditions`, and `lastrelay` commands and their active localization/documentation. Multiplayer reconnect and pooled-progress cases remain explicitly outside this Solo fixture.

### Verification

- The fresh Java 25 test/build passes with `62` tests in `22` suites. The resource validator confirms `2361` matching EN/DE/ES keys, and both archives embed `2.3.0-unreleased.8`. No Minecraft client or manual gameplay test was started.

## 2.3.0-unreleased.7

Build date: 2026-08-31

### Architecture and reliability

- Audited every active Daily and Weekly objective against its authored target, event hook, shared profile, turn-in rules, completion, and reset path. Existing action/drop correlation, mature-crop and right-click-harvest handling, Fortune-aware drop tracking, furnace/crafting/trade/breeding/shearing hooks, atomic delivery consumption, and shard-bonus target profiles remain intact.
- Replaced the Beehive interaction's ordinal-based game-event injections with hooks tied directly to the successful shears-damage and bottle-consumption operations. Both paths remain server-only and still require a full Bee Nest or Beehive.
- Added targeted regressions for stem-independent Autumn Harvest fruit, valid/invalid honey harvesting, every corrected Daily party profile, and persistence of the shared turn-in ledger.

### Bug fixes and improvements

- Autumn Harvest now counts pumpkins and melons broken after quest acceptance regardless of whether a generated or player-grown stem is still adjacent. Inventory that existed before acceptance still does not count, and each block-break event advances only once.
- Fixed shared Daily profiles for Fresh Finery, Woodcutting, and Coal Mining. Parties now pool the current pet-collar recolor counter, both Woodcutting objectives, and the Coal Mining quest's actual raw-coal key while retaining the legacy collar completion flag for old saves.
- Made shared inventory turn-ins reconnect-safe. Once an eligible party claim consumes its bundle, a persisted server-owned ledger lets grace-period members claim the same shared completion without submitting the items again; leaving or expiring from the party copies that proof to personal quest state, while normal day/week resets clear it.
- Prevented partial-inventory anvil shift-clicks from dispatching the same successful output through both the normal result hook and quick-move fallback.
- Made the one-time Network specialization explicitly two-step. The first command previews the permanent choice and benefit; only the same command with `confirm` applies it.

### Verification

- The fresh Java 25 test/build passes with `60` tests in `21` suites. The resource validator confirms `2354` matching EN/DE/ES keys, and both archives embed `2.3.0-unreleased.7`. No Minecraft client or manual gameplay test was started for this audit pass.

## 2.3.0-unreleased.6

Build date: 2026-08-31

### Architecture and reliability

- Replaced viewport-relative surface-map rasterization with buffered, world-aligned cells. Wayshrine and Trade Route maps now reuse overlapping raster data while panning, and projection regression tests prove that the same world position retains the same pixel phase after moving away and back.
- Replaced the Journal Network tab's flat line payload with structured summary, village, and guild records. The client now builds independently collapsible cards instead of reconstructing a long server-formatted text block, and symmetric sender/receiver limits prevent oversized future lists from shifting the packet stream.
- Added resource regressions for Atlas backgrounds, all 33 Surveyor's Compass textures, the Apiary painting, Notice Board art, Village Ledger, and all five Trust icons, including exact dimensions, RGB/RGBA depth, alpha expectations, and protection against palette quantization.
- The fresh Java 25 test/build completed with `57` tests in `19` suites; the resource validator confirmed `2353` matching EN/DE/ES keys, both archives embed `2.3.0-unreleased.6`, and the prior `.5` plus published Stable artifacts remain byte-identical. No client was started for this pass.

### Bug fixes and improvements

- Made `Shadows on the Trade Road` rescue setup reliable on Peaceful and other difficulties. Candidate sites are now limited to roughly `320â€“500` blocks, accepted only when the entire spaced merchant formation fits on dry safe ground, and relocated or clearly rescheduled if the final spawn still fails. The admin rescue test also establishes the required night immediately; Peaceful keeps its visible merchants and escort path while spawning exactly zero hostile waves.
- Stopped Wayshrine-map pixels from subtly changing after a drag. Panning no longer invalidates the complete surface texture on release, while zoom and explicit recentering still rebuild deliberately.
- Fixed the Wayshrine rename field's pale doubled-looking text with a darker single-pass ink treatment, clearer placeholder, and stronger parchment contrast.
- Rebuilt the crowded Network tab into a next-action card, compact rank/profile summary, one condition-accented card per village, and a separate guild summary. Crisis, Strained, Stable, Recovering, and Thriving remain readable in text and gain red, amber, gold, teal, and green secondary accents.
- Reworked the Guild Notice Board around a new text-free `400 x 207` inner illustration with three integrated offer plaques, a fixed profile ribbon, two-line localized offer titles, aligned item/amount/reward/support zones, and click targets matching the painted cards. Selection and delivery remain server-authoritative.
- Reduced Charter landmarks from `30` to `22` pixels and proportionally reduced their backing, lock, completion mark, hover offset, and hitbox. Replaced the over-detailed Village Ledger with a simpler book-and-compass medallion, and replaced all five Trust emblems with centered limited-palette Minecraft-style silhouettes.
- Downscaled the three Guild Atlas backgrounds to `1184 x 592`, all 33 Surveyor's Compass textures to `128 x 128`, and the Apiary Charter painting to `256 x 256` using Lanczos while retaining RGB/RGBA data. Those targeted resources fell from `13,820,358` to `5,125,859` bytes, a reduction of about `8.69 MB` (`62.9%`).

## 2.3.0-unreleased.5

Build date: 2026-08-30

### New features

- Added non-destructive visible reactions for every Living Village condition. Crisis, Strained, Stable, Recovering, and Thriving villages now use bounded ambient particles, while a completed recovery can play a short celebration; no player blocks are replaced.
- Guild invitations, promotions, leadership transfers, and removals now accept cached player profiles, so an operator or guild leader can manage a member who is currently offline without touching that member's personal story, Archive ownership, or unique tools.
- Added the targeted `/vq admin unreleased testsetup [player]` QA entry point for mechanics that still need real play. It prepares five village identities and conditions, route consequences, Wayshrine energy, rank-2 guild state, rank-2-threshold network renown, required delivery items, an interactive ordered guide, and a Journal launch. Existing guilds are preserved.
- Added focused `/vq admin unreleased guide [player]`, `/vq admin unreleased conditions`, and `/vq admin unreleased lastrelay` helpers. The guide intentionally excludes deterministic removal, resource, migration, NBT, balance-math, and invalid-payload checks already covered by automation.

### Architecture and reliability

- Split party persistence, inventory handling, session identity/lifecycle, member messaging, runtime records, and view construction out of `QuestPartyService`. The remaining facade keeps the public integration surface while domain rules live in focused package-private modules.
- Split trade-route legacy data access, geometry/ferry calculations, route-inventory handling, surface resolution, incident approaches, and survey serialization/validation out of `TradeRouteService`.
- Split daily-quest catalog and inventory rules, Questmaster party/guild payload construction, Living Village Notice Board logic and atmosphere effects, Journal content/data/cards, Living Network commands, admin UI previews, and Living Network payloads into dedicated modules.
- Replaced positional Journal tab-icon coupling with icon keys owned by each section and retained the packaged-resource regression test for all five icons.
- Added explicit automated coverage for route geometry and surveys, Last Relay guarantees, Shadows balance/Peaceful behavior, Living Village state/migration/admin fixtures, request selection, guild persistence and roles, party persistence, Prosperity bounds, Journal icons, and continued absence of the removed Peace Armor resources.

### Bug fixes and improvements

- Kept every new Notice Board action server-authoritative: the server regenerates and validates the selected offer before removing inventory, so stale or forged client actions cannot consume supplies.
- The targeted QA fixture binds its first synthetic route and village record to the current real inhabited village when one is available. This permits a real Notice Post delivery test while retaining the other four identities as synthetic inspection fixtures.
- Last Relay QA now prepares fresh baseline freight and positions Route 1 immediately before its midpoint, allowing the story-critical incident bypass to be verified without waiting through a full route cycle.
- Offline/reconnect acceptance remains an explicit two-profile manual check; automated persistence tests cover stored party/guild state, but do not pretend to replace real client disconnect timing.

## 2.3.0-unreleased.4

Build date: 2026-08-30

### Bug fixes and improvements

- Fixed the new Journal Network tab rendering Minecraft's black-and-magenta missing-texture tile. The tab now uses the packaged `icon_social` network/community artwork, each section owns its icon key instead of relying on a parallel positional array, and a regression test verifies that all five Journal tab textures are present in the runtime resources.

## 2.3.0-unreleased.3

Build date: 2026-08-29

### Bug fixes and improvements

- Removed the obsolete alpha-era Peace Armor side system. Its four shapeless recipes, automatic recipe-book discoveries, lore-driven global monster-damage cancellation hook, dedicated handler, exclusive white-flower tag, and localization entries are gone. Existing pieces remain valid vanilla leather armor with their saved custom name and lore, but no longer grant probabilistic or full-set monster immunity; no custom item registry ID or world progress is removed.

## 2.3.0-unreleased.2

Build date: 2026-08-29

### New features

- Completed the planned `Living Village Network` content batch. Each Notice Board now presents three server-authoritative choices generated from village identity, current need, condition, prior delivery, personal trust, Adventure Profile, network specialization, and optional guild project. Choices remain deterministic, avoid immediate repeats when possible, always use ordinary obtainable resources, and are revalidated before inventory removal.
- Connected route arrivals now strengthen the concrete destination village and build renewable Wayshrine energy. Matching named freight contributes more, freight offers prioritize current recorded needs and identify matching routes, every three energy steps create a bound-shrine charge, and a completed supply project can create another charge. Magic Shards remain the fast reserve rather than the only sustainable source.
- Added explicit `careful` and `bold` incident plans per route. Careful operation reduces normal incident frequency, destination strain, and rewards while adding a protected journey; Bold increases incident opportunities and rewards at higher repairable risk. Required story incidents still bypass normal prevention.
- Added server-owned `RELAXED`, `STANDARD`, and `HARDENED` Adventure Profiles for request quantities, hostile pressure, incident protection, and bounded failure strain. Profiles never remove content or grant exclusive rewards; Peaceful remains a zero-hostile completion path.
- Added optional persistent multiplayer guilds with Leader, Steward, and Member roles, invitations, shared renown, and Common Reserve, Waystation, or Archive Exchange projects. Personal story rewards, Guild Archive ownership, and unique tools remain personal.
- Added a five-rank bounded network-prestige path with cosmetic honor titles and a one-time Steward, Courier, or Wayfarer specialization. The Journal now has a dedicated Network tab containing the current best action, every village's trust/condition/need/supply/energy, profile, guild state, prestige, and specialization.

### Bug fixes and improvements

- Upgraded living-village persistence to schema `2` with safe defaults for route arrivals, repairable failures, energy progress, owner renown, and specialization. Optional guild data uses its own versioned world SavedData, so a missing guild layer cannot damage personal quest state.
- Trusted and Allied bonds now provide concrete visible commission benefits through lower quantities and improved rewards; Allied work also supplies more. Village condition changes urgency and reward without creating an unbounded quantity ladder.
- Route incident failure can no longer silently affect only an abstract route status: it produces a bounded destination consequence with a hard repair floor, while successful board work and freight restore it. Offline time still causes no supply decay or missed-day punishment.
- The upgraded Lens provides a one-time in-world introduction to the system, Caravan Ledger bond cards show condition, need, supply, and Wayshrine energy, and route details expose the selected incident plan.
- Full progress reset also removes shared guild state. Added migration, NBT roundtrip, three-choice generation, anti-repeat, trust/profile balance, route-energy, repair floor, guild-role/project, prestige, specialization, and Peaceful-profile regression coverage.
- Added Leader-only guild transfer and member removal so an offline member cannot permanently trap the founder in a guild. Route energy now advances only when the destination has a bound Wayshrine, preventing generated charges from disappearing into an unavailable endpoint.

## 2.3.0-unreleased.1

Build date: 2026-08-29

### New features

- Began `Living Village Network` with a dedicated, explicitly versioned SavedData model. Every discovered Granary, Forge, Pasture, Apiary, and Archive village now receives a bounded supply condition, one of two identity-specific current needs, support progress, completed supply cycles, and revision metadata without replacing its existing Known/Trusted/Allied bond.
- Existing 2.2.x villages migrate lazily and idempotently to a safe `Stable` supply state. Missing or malformed legacy fields receive deterministic defaults, and repeated inspection or reload does not duplicate or advance village state.
- Guild Notice Post deliveries now improve the village's visible supply state. A delivery matching the current need contributes more support, while every previously valid request remains useful and completable; finishing a supply cycle selects the village identity's other need instead of raising quantities forever.
- The Cartographer's Lens inspection and Guild Notice Board expose the current village condition, primary need, and exact supply progress in English, German, and Spanish.

### Bug fixes and improvements

- Kept personal village trust and mutable network condition as separate data, so a future shortage cannot remove an earned Wayshrine tier or story unlock.
- Full admin progress resets and the marker-guarded shrine test-profile setup/reversal now clear the matching 2.3 network records, preventing synthetic villages from leaking into later real village indices.
- Added serialization, migration, idempotence, bounded-cycle, identity-need, and matching-delivery regression coverage for the 2.3 foundation.
- Includes the complete save-compatible `2.2.1-unreleased.1` quality, balance, accessibility, economy, recipe discovery, Journal, Last Relay, and Peaceful-story work.

## 2.2.1-unreleased.1

Build date: 2026-08-28

### New features

- Added difficulty- and nearby-party-aware scaling for the `Shadows on the Trade Road` combat encounters. Peaceful uses an explicit escort-success path with no hostile waves, so Vanilla mob removal cannot block the story.
- Added a story-safe `Last Relay` incident guarantee: after its fresh freight contract arrives, the next eligible route midpoint starts an incident regardless of route quality, patrols, Roadwarden charges, or the normal random roll. `MAP_ONLY` worlds may complete the relay through the freight arrival itself.
- Recipe-book discoveries now trigger from each recipe's signature ingredient or story component instead of requiring the complete crafting bundle at once.

### Bug fixes and improvements

- Rebalanced Village Festival and Guild Ceremony into small, self-funding three-use services with a guaranteed minimum bonus per payout; buying either service can no longer be an unavoidable currency loss.
- Replaced the harshest prime-number story requirements with readable stack-aligned goals, reduced the longest Restless Pens ride, and lowered the crowd requirements for Market Day and the Shepherd's Call.
- `The Quiet Hives` now accepts the required carried honey supplies regardless of how they were obtained, while direct harvesting still records normal progress.
- `The Master's Edge` accepts one Sharpness and one protection-family enchanted book as its training proof, including books acquired outside villager trading; the crafted and enchanted equipment turn-in remains intact.
- The Journal overview's `Next step` card now shows the highest-priority active quest and its current authoritative progress instead of generic advice.
- Corrected Wayshrine charge wording so two-charge Known journeys are never described as using a single charge.
- Updated the active-line README, shrine documentation, economy documentation, generated config heading, and Guild Path location for the current 2.2.x line.
- Retained the marker-guarded shrine test-profile recovery command from the private `2.2.0-unreleased.3` recovery build.

## 2.2.0-unreleased.3

Build date: 2026-08-28

### Bug fixes and improvements

- Added the temporary, marker-guarded `/vq admin shrines reverse [player]` recovery command. It removes the persistent shrine test profile, clears its five synthetic routes and shrine/archive state, subtracts the fixture's 300 Silvermarks from both wallet and earned-currency statistics, and relocks the Caravan Yard unless the real Empty Caravan story already earned it. Genuine story-derived Lens and Sigil flags remain intact; inventory items are intentionally untouched.

## 2.2.0

Release date: 2026-08-28

### New features

- Added a dedicated `Village Quest` tab to the vanilla crafting recipe book. All eight mod recipes are grouped there and unlock automatically, with the normal recipe toast, as soon as the player carries the complete required material set; the craftable-only filter and vanilla recipe placement continue to work normally.
- Added the journal `Guild Atlas` as a long-term progression world. `Guild Path` follows eleven tools and relics across Homestead Bay and the shrine road; `Charters` turns all eight permanent village projects into landmarks; `Trust` presents the five parallel reputation disciplines as a friendly static guild roster. The two landscape pages use localized server-backed status markers, hover-only detail cards, current-goal recentering, and fixed 100% scale, while the roster keeps all five standings and milestone bars visible together.
- Replaced Guild Notice Post chat inspection with a dedicated Village Quest request interface. It presents the requested stack, carried progress, Silvermark reward, current Known/Trusted/Allied bond, completed-request count, next threshold, next perk, wallet, and a server-authoritative delivery action.
- Rebalanced Guild Notice Post progression into a multi-day village relationship: each village accepts one delivery per configured daily reset, reaches Trusted after two completed requests and Allied after eight, and progresses independently from other villages. The catalog now contains twenty requestsâ€”four per village identityâ€”with fivefold delivery quantities, difficulty-scaled rewards, and a deterministic no-repeat rotation. Successful delivery atomically removes the exact requested inventory amount; locked or incomplete attempts remove nothing. Homestead Wayshrines now count as Allied endpoints instead of lowering an earned village rate.

### Bug fixes and improvements

- Removed the Guild Path teaser from the Questmaster's Special category and moved long-term progression into the journal itself, eliminating the unclickable phantom `1` badge and keeping Special reserved for real quest or Archive offers. Server counts still require matching category IDs, and the client suppresses category counts whenever no matching entry was actually received.
- Replaced the old journal Trust and Legacy text lists with the unified Guild Atlas. Atlas and ordinary journal pages now share one thin spruce/brass/teal outer frame without stacking a second border, avoiding doubled edges, corner seams, and right-side gaps. The gold title plaque visibly overlaps the artwork, `Close` lives directly on the content, and coins plus redundant zoom controls are absent. Compact high-contrast detail cards on the map pages choose the free side of their hovered landmark, never cover the pointer or source marker, and disappear as soon as the pointer leaves both; no click is required.
- Replaced the pale Atlas sidebar book with the stronger teal-and-gold Guild volume and moved the parchment-and-quill emblem to Guide. Trust no longer behaves like a third draggable landscape: it now uses a bright generated parchment roster inside the existing outer frame, five separately generated and deliberately downsampled `32 x 32` emblems, visible rank/reputation text, colored milestone bars, and full next-unlock hover details. Its native-screen polish pass centers the five-row group higher and farther left without losing the botanical edge ornaments and moves every localized label clear of the medallion leaves. Farming, crafting, animals, trade, and wardens remain parallel and unlocked rather than receiving a false sequential route. Charters now uses eight round generated map medallions instead of surrounding tiny plaque items with coarse square inventory-style frames; progression badges and hover details remain server-backed.
- Removed the superseded high-resolution draggable Trust-map texture from the runtime package; the active static roster is now the only Trust-page background shipped in the mod.
- Rebuilt all eight Charter map medallions around large single-purpose silhouettes, a calm opaque interior, and a slimmer brass ring. Their compact runtime footprint now sits on a closely fitted dark pixel-rounded backing, keeping ledger, hive, forge, market, pasture, watch, caravan, and Wayshrine symbols distinct from the painted map without returning to square item frames.
- Reworked the six purchasable Charter decorations into shallow octagonal `1 x 1` wall medallions using matching `64 x 64` faces. Existing IDs, Pilgrim project unlocks, drops, support checks, and wall orientation remain intact, while the model and directional selection shape now follow the rounder silhouette instead of the old rectangular plaque.
- Removed the remaining one-pixel matte remnants from the shared Atlas frame: both left corner fringes, the inner-right rail, the long outer-bottom seam, and the neutral row below the top oak rail. Path, Charters, Trust, the ordinary Journal, and the Guild Notice Board now keep a clean transparent silhouette and a closed inner edge against bright world backgrounds.
- Made the configured inventory key close every Village Quest screen consistently. Text entry remains protected while renaming a Wayshrine, so letters bound to the inventory key can still be typed normally.
- Added a localized first-open Guild Atlas tutorial and progression mist for the two landscape pages. The one-time overlay explains dragging, hover landmarks, and the next currently reachable goal; afterward, a dark map-anchored fog keeps unreached regions subdued and clears around completed or currently available milestones without shimmering while the painted world is dragged. The static Trust roster intentionally has neither dragging nor fog because all five tracks are available in parallel.
- Fixed Guild Atlas Trust detail cards showing literal placeholder braces instead of the localized reputation value and rank.
- Moved the Cartographer's Lens introduction and shrine-story availability to two installed routes instead of three, reducing the gap before the new content while keeping its completed-freight and Caravan Yard requirements.
- Reworked Broken Heartstone recovery into an intuitive owner-only mining action. Its central Milestone now has wool-like mining time with the existing stone sound, yields the Cracked Shrine Core exactly once, suppresses its decorative block drop, removes the temporary trail map, and remains protected from other survival players.
- Added a shared conservative wilderness-site validator for the Broken Heartstone ruin and Starreach cache. It requires dry, level natural ground and rejects villages, route/home/shrine anchors, old inhabited chunks, tracked player terrain edits, block entities, and common construction traces before replacing terrain.
- Tagged both quest maps, remove them automatically at successful recovery, and added controlled trail abandonment. Reaccepting preserves and reissues an already placed unresolved site rather than generating repeated ruins; normal quest progress no longer exposes fallback coordinates.
- Opened Wayshrine binding to recorded `Known` villages with progression-scaled terms: Known endpoints use double fare, two charges, and ten minutes; Trusted use normal fare, one charge, and five minutes; Allied use normal fare, one charge, and four minutes. The guest multiplier remains layered on top, and destination tooltips expose the exact terms before travel.
- Rebuilt the Guild Notice Board as a smaller dedicated screen with clamped carried progress, compact request/reward presentation, and a horizontal bond path instead of reusing an oversized generic journal board.
- Added `/vq admin uitest noticeboard [known|trusted|allied]` as a non-persistent direct preview of every Guild Notice Board layout state for localization and GUI-scale checks.
- Added `/vq admin uitest wayshrine [owner|guest]` as a non-persistent five-shrine preview with mixed bond tiers, representative charges and fares, and inert synthetic indices for safe screenshot and layout checks.
- Polished the dedicated Guild Notice Board after native fullscreen and compact-window review: its wallet now clears the upper-right crystal fitting and aligns vertically with the title plaque, while the parchment backing extends safely beneath every scaled frame edge without a transparent seam.
- Rebuilt the Guild Notice Board around a text-free illustrated inner asset at the Guild Atlas's native frame size. A pinned commission parchment now gives the requested item a large circular display, separates the wax-seal reward, integrates delivery progress, and presents Known, Trusted, and Allied as three brass medallions joined by a teal guild cord. Dynamic localized text, inventory items, rewards, server-authoritative delivery, and wallet values remain code-rendered. The final readability pass replaces the medallion placeholders with dedicated `24 x 24` current/completed/locked guild seals, centers all three precisely in their painted sockets, subdues locked stages, moves the next unlock into the bond divider, reduces the request copy to the still-needed amount, strengthens small-label contrast, and keeps the complete bond sequence plus Wayshrine explanation in the hover tooltip.
- Made reissued Guild Archive tools update visibly as soon as an older serialized copy returns to the carried inventory. Superseded relics receive their red invalid name and lore within five server ticks and lose their enchanted glint while the existing server-authoritative generation check remains final.
- Removed the completed one-off admin fixtures `shrines ruintest`, `shrines boardtest`, `shrines crafttest`, and `archive testsetup`, including their unreachable state flags, methods, localization, and stale documentation. Broader diagnostics, resets, and reusable non-persistent UI profiles remain available.
- Fixed the server-config startup log using unsupported formatted placeholders, eliminating the Log4j parameter-mismatch warning.
- Fixed active Wayshrine crystals becoming visibly tick-stepped in long-running worlds after float precision discarded the per-frame partial tick. Rotation and bobbing now retain frame interpolation without changing their speed or range.

- Sunk the authored Broken Heartstone ruin one block into its validated natural site. Its floor now replaces the surface layer instead of sitting as a raised platform above it.
- Rebuilt the Guild Milestone's animated teal rune treatment on all four sides and removed the two one-sided lower protrusions from the Guild Wayshrine.
- Expanded the Guild Notice Post into an approximately two-block-wide, two-block-tall guild board with long oak legs, brass joinery, a clean wooden reverse, and a generated 128-pixel notice surface showing posted routes, supply tallies, seals, and request sheets. The live localized request remains available through interaction.
- Removed coplanar faces and out-of-range automatic UVs from the expanded board, eliminating camera-angle flicker and atlas bleeding around its frame and feet. The Guild Milestone's animated rune is now carved directly across all four pillar faces instead of appearing as four attached plaques.
- Added a reversible model-only material trial for the shrine set: Guild Wayshrine and Notice Board timber now reference vanilla Spruce Log grain, while shrine masonry references Deepslate Tiles and Deepslate Bricks for exact vanilla texel density. No authored source texture was overwritten. Newly placed Notice Boards also rotate their posted face toward the placing player.
- Refined the accepted Notice Board material trial: upright posts retain Spruce Log bark, while the broad back, feet, and crossbeams use Spruce Planks. Oversized wooden faces are segmented with native texel density instead of stretching one texture across the complete two-block silhouette.
- Finished the shrine-set material pass with a recessed aged-brass crown on the Guild Milestone and a shallow dark-spruce cross brace on the Notice Board reverse. The board front remains unchanged while its back now reads as supported joinery rather than an empty wooden wall.
- Refined the final world-model review: the Notice Board artwork now fits fully between its uprights, four narrow longitudinal braces replace the bulky rear cross, and the Milestone crown carries a generated transparent broken-crystal inlay over a calm polished-deepslate recess.
- The protected Broken Heartstone Milestone now collapses without dropping itself immediately after its Cracked Shrine Core is recovered. The recovery flag and item are committed first, then a resonant amethyst cue and the normal block-break effect remove the one-use quest artifact from the world without allowing duplicate cores.
- Fixed valid dry terrain near a dimension's minimum build height being rejected unconditionally. The authored `7 x 3 x 7` ruin now spawns correctly in shallow Superflat and compatible custom dimensions while retaining the existing water, obstruction, slope, village-distance, chunk, and world-border safeguards.
- Verified the complete reveal path ingame in the shallow Superflat test world: the trail map marked X 524 / Z 500 and the normal shrine scan placed the authored ruin at that position without using a direct structure-placement command.

## 2.2.0-unreleased.1

Build date: 2026-08-20

### New features

- Added `The Shrines Between Roads`, a six-chapter post-Caravan-Yard story arc that begins after `The Empty Caravan`, three connected villages, and three completed freight contracts. It introduces village study, a generated ruined shrine site, three guild craftspeople, the first activation, a trust chain, and a final live freight relay.
- Added persistent identities for connected villages: Granary, Forge, Pasture, Apiary, or Archive. The Cartographer's Lens records each village, its Known/Trusted/Allied bond, and a rotating local request; Guild Notice Posts accept the delivery and advance that bond.
- Added the two-block 3D Guild Wayshrine with separate active/inactive states, a softly pulsing emissive heartstone, active-only block light, animated particles, owner-bound destinations, safe-arrival validation, distance-based Silvermark costs, cooldowns, and combat/route-incident locks. Trusted connected villages and the Homestead can host a shrine.
- Replaced the compact Wayshrine list with a responsive Village Quest map board: terrain-backed clickable shrine markers, destination cards, distances, coordinates, exact prices, a live cooldown, the shared Crown/Silvermark wallet, and an embedded custom-name editor. Owners keep normal prices and exclusive rename/break rights; guests may share any active physical network without their own Sigil for double the normal travel fee, avoiding duplicate shrines around multiplayer villages.
- Added a dedicated `Village Bonds` page and Wayshrine markers to the Caravan Ledger. The route map now includes recorded village identities, current requests, bond progress, shrine coordinates, and the expanded long-range zoom controls from Unreleased 1.
- Added the Guild Notice Post, Emberglass Lantern, and Guild Milestone as fully modeled placeable 3D blocks with recipes, loot tables, mining tags, and matching voxel collision shapes. Their generated 64x64 material art now carries slate masonry, aged brass, oak grain, pinned parchment, and an irregular animated Emberglass glow instead of flat placeholder colors.
- Added the Wayfarer's Sigil, the temporary Cartographer's Lens, Cracked and Restored Shrine Cores, and the optional Guild Courier's Satchel. After the introductory three-village study, the Lens is fitted permanently into the Caravan Ledger; the Sigil also handles shrine, milestone, and route inspection so the story does not burden players with separate Mallet or Waystone inventory items. Dormant and attuned waystones now exist as the inactive and awakened crystal states of placed Wayshrines.
- Added three shrine-network route incidents: `Shattered Waystone`, `Stranded Shrine Pilgrims`, and `Runes Gone Dark`; they enter the incident pool only after the Wayfarer's Sigil has been unlocked.
- Added `/vq admin shrines testsetup [player]` for a self-contained shrine-content test profile. The active resource line includes all new keys and the finished runtime assets required by the mod.
- Magic Shards can now charge a bound Wayshrine with five shared journeys, up to fifty stored per shrine. Charging requires a second right-click on the same shrine within ten seconds, preventing accidental shard loss. The Wayshrine board shows the live charge reserve and lets each traveler choose between one arcane charge or the normal Silvermark price; shared guests may contribute and consume the same public reserve.
- Added the Questmaster's `Guild Archive` recovery ledger for unique earned tools. Reissued relics carry a server-authoritative owner and serial generation, making every older copy inert even inside unloaded chunks or third-party storage without scanning those inventories. The first replacement is free, later replacements cost `4` or `8 Silvermarks`, each record has a one-Minecraft-day cooldown, and every request requires a second confirmation within ten seconds.
- Added stage-aware free recovery for the temporary Cartographer's Lens and Cracked Shrine Core. A first lost Restored Shrine Core is restored before the first binding; after the network is established, further cores can be recommissioned from renewable materials instead of permanently locking shrine construction.

### Bug fixes and improvements

- Unified the Broken Heartstone ruin and Starreach Ring cache behind a dry-land target selector. Their distant maps now prefer non-ocean, non-river biomes without loading remote chunks; if the exact marked terrain is still waterlogged, obstructed, or unsuitable, the search follows the player at bounded intervals until nearby dry open ground is available instead of retrying the same invalid coordinates forever.
- Protected the unrecovered Broken Heartstone milestone from survival breaking, pistons, and explosions. The protection covers every player who could otherwise lose the unique quest interaction, while creative administrators and the recovered post-quest decoration remain removable.
- Completed the German and Spanish localization pass for all new shrine-story, village-bond, route-event, Wayshrine, item, Satchel, and map text. All three language files retain matching keys and placeholders.
- Wayshrine travel is server-authoritative and rejects forged target indices, remote activation, missing or inactive destinations, unsafe arrival spaces, insufficient funds, active combat, and unresolved route incidents.
- Fixed held-item interaction on Guild Wayshrines so the Wayfarer's Sigil and Magic Shard reach the block reliably instead of depending on Minecraft's empty-hand fallback.
- Replaced the fixed-offset forgotten shrine with a Ring-quest-style trail map and randomized distant search region. On approach, the quest resolves dry, nearly level natural ground away from villages and places the authored `7 x 3 x 7` mossy Heartstone ruin exactly once; its carved Guild Milestone yields the Cracked Shrine Core.
- Added isolated travel-cost boundary coverage and kept the existing route, ferry, and reset regression suite intact.
- Rebuilt the Wayshrine board around its own generated Village Quest asset: the terrain map now sits in a recessed map frame, five destination slots occupy a dedicated ledger, shrine/charge status has its own ribbon, the wallet clears the brass corner, and three fixed footer wells use concise actions with detail tooltips instead of clipped destination names.
- Refined the rebuilt board after fullscreen review: the wallet is centered in the right-hand oak header, the redundant floating destination caption is gone, the charge counter clears its gemstone fitting, and every footer label now sits optically centered in its button well.
- Replaced the regular interpolated lantern and active-shrine pulse with restrained irregular glow timing: long calm holds are interrupted by brief, non-sequential intensity changes instead of a continuous disco-like cycle.
- Replaced the Wayshrine's blocky central heartstone with a compact faceted Magic-Shard crystal that floats freely inside the frame instead of filling both model halves. Full-face crystal UVs keep its cyan-violet facets coherent, its emissive layers pulse on an irregular calm rhythm, and the inactive state remains visibly dormant.
- Repainted the retained Guild Courier's Satchel, Wayfarer's Sigil, Cartographer's Lens, and both Shrine Cores as detailed transparent 32-pixel sprites in the established Village Quest brass, slate, parchment, cyan, and violet visual family. The tall Wayshrine inventory model is also scaled down to clear its slot.
- Refined the Caravan Ledger at distant zoom levels: settlement labels now shrink, shorten, avoid one another, and disappear at the two widest scales instead of piling up at full size, while the percentage badge reports all ten actual zoom steps. The four header tabs and their icons are smaller and centered inside the free left-hand header area so they no longer collide with the page title.
- Scaled the Emberglass Lantern correctly in inventory, hand, frame, and dropped-item contexts instead of rendering the untransformed world model at almost full block size. Clicking a Wayshrine destination card now recenters the embedded map onto that shrine.
- Unified all four new placeable block items to the same compact inventory, hand, frame, and dropped-item transform. The tall Guild Wayshrine and Guild Notice Post now sit centered inside the inventory grid rather than crowding adjacent slots.
- Rebuilt the Wayshrine heart as a small asymmetric three-part Magic-Shard cluster driven by the existing client-only block-entity renderer. Active crystals rotate and bob with a calm irregular cyan/violet emissive pulse; inactive crystals remain dim and static, with no server ticker, chunk loading, packets, or external rendering dependency.
- Made the Wayshrine map use the main Caravan Ledger map's exact ten zoom factors, percentage labels, direct stepped wheel behavior, panning scale, and network-bound coverage. Destination-card clicks now recenter without an extra interpolated zoom animation.
- Active Wayshrines no longer require every traveler to own or hold a Wayfarer's Sigil. The registered owner's Sigil is required only to bind, awaken, and inspect; shared guests can open and use an active network directly for double the coin price, while rename and survival breaking remain owner-only.
- The shrine-specific admin fixture now clears the incidents intentionally seeded by the general route fixture, so `/vq admin shrines testsetup` can always exercise travel. The normal `/vq admin routes testsetup` keeps its incident scenarios.
- Restored hidden compatibility registrations for the removed Roadmender's Mallet and Dormant/Attuned Waystone prototype IDs. Old Unreleased saves load cleanly and migrate carried prototypes to the retained Sigil or placed-Wayshrine flow instead of logging unknown-item decode errors.

## 2.1.2-unreleased.1

Build date: 2026-08-09

### Bug fixes and improvements

- Extended the Caravan Ledger map with six additional zoom-out levels while preserving its previous default scale. A network containing only a Homestead can now show several thousand blocks at once, making villages around 1,000 blocks away practical to locate before registration.
- Fixed Caravan Ledger registration failing from village paths, squares, gaps between structure pieces, and the outer districts of large CTOV settlements. Detection now accepts the complete horizontal footprint of an already-loaded generated village plus a small edge margin; the destination must still contain a living villager and arbitrary villager groups remain ineligible.
- Corrected numbered Sources packaging so its embedded `fabric.mod.json` carries the same resolved Unreleased version as the Runtime instead of the Gradle source placeholder.

## 2.1.1 - Homesteads & Wayfinding

Release date: 2026-08-09

### New features

- A player-built base can now become the home of the trade network as soon as the `Market Charter` grants the Caravan Ledger. Use the ledger twice on safe Overworld ground to confirm a personal `Homestead Trade Post`; existing routes must be removed before moving the home, while every destination must still be a real inhabited vanilla or CTOV village. The later Caravan Yard remains the expansion from one route to five rather than an extra lock on using your own base.
- Added a distinct Homestead map marker, keeping personal bases visually separate from generated village nodes on the ledger and live minimap.
- Added ocean ferry segments to surveyed routes. Mark waypoints while actually traveling through an `#minecraft:is_ocean` biome and the installed route receives a dashed blue sea lane, a bespoke boat marker, and a live arrival timer on both maps. The last safe land point before each sea leg becomes a real boarding anchor: an observed physical group waits there, gathers its formation, and only then transfers into the virtual crossing. Unobserved routes retain immediate background travel without loading chunks. Lakes and rivers never become ferries and must be bypassed or crossed by a constructed bridge.
- Added persistent per-world terrain-map tiles under `.minecraft/village-quest/map-cache`. Singleplayer saves, multiplayer servers, dimensions, and map-quality levels remain separated; live loaded terrain refreshes stale tiles, while retention and a size limit prevent unbounded growth.
- Added safe server and client configuration files under `.minecraft/config/village-quest/`. Reset timezone/day/hour, player-built yards, physical-caravan density, HUD/minimap position and scale, notifications, sounds, marker visibility, map quality/cache limits, and tutorial hints can now be configured without changing saves.
- Added `Reduced` and `Map only` physical-caravan modes. The virtual economy and moving map markers continue normally; reduced mode uses one nearby trader, while map-only mode avoids physical incidents that could not be resolved without NPCs.
- Added the read-only `/vq diagnose` support report. It shows the active reset zone, route/home state, physical-caravan mode, route progress, road quality, waypoints, incidents, loaded traders, possible stuck groups, and orphaned tagged entities. Admins may inspect another player with `/vq diagnose <player>`.
- Added a configurable `.` keybind for toggling the Quest Tracker. It shares the clean `Village Quest` controls category with the existing `,` minimap key.
- Gave all eight active Village Quest tools and relics one coherent Minecraft-style visual family. The Caravan Ledger and Roadwarden Horn now have proper project-specific sprites, while the Magic Shard, Starreach Ring, Merchant's Seal, Shepherd's Flute, Apiarist's Smoker, and Surveyor's Compass received matching hand-finished replacements.

### Bug fixes and improvements

- Extended `Restless Pens: New Pastures` from `930` to `4,800` blocks of horseback travel. Routine distance ticks are now silent, while reaching the full exploration goal keeps its rewarding completion cue.
- Rebalanced `Bakehouse Help` so its fresh-wheat target includes the grain consumed by the required bread. Following the staged instructions now naturally leaves the complete wheat-and-bread delivery bundle for the Questmaster.
- Added a visual milestone bar to every expanded Trust card. It shows current progress toward the next unlock or Mastery rank, including the exact reputation target, instead of leaving long-term advancement as plain prose.
- Corrected the Journal's Prosperity shortcut to follow the same access rule as the server. It now appears after a matching Apiary, Forge, Market, Pasture, or Road Watch projectâ€”or existing route accessâ€”instead of being exposed by the always-present Village Ledger; the Guide now explains that the Market Charter introduces the provisional first route.
- Anchored terrain-map cells, height shading, shorelines, and decorative marks to a fixed world grid. Panning now keeps a constant viewport footprint and reveals another part of those same cells instead of choosing a new screen-relative sample set, so returning to the same area preserves its exact illustrated terrain pattern.
- The full map and minimap now honor client options for player, village, caravan, and route-line visibility. Tracker and minimap position, scale, and background opacity are also applied at render time.
- Daily and Weekly reset calculations now follow the configured server timezone with daylight-saving-safe boundaries. `AUTO` uses the Java timezone of the integrated or dedicated server, so a US-hosted server no longer inherits a hard-coded Central European reset.
- Quest feedback sounds and availability/caravan notices now respect each connected player's local preferences. These settings do not alter authoritative quest or route progress.
- Added isolated regression tests for daily, weekly, non-European timezone, and daylight-saving transitions without changing existing quest turn-in behavior.
- Rebuilt the Surveyor's Compass as a deterministic 32-frame instrument: only the inset direction dial rotates, the aged-brass housing stays perfectly fixed, and readable cardinal marks preserve the established `N points to the target` behavior.
- Removed verified duplicate or unreachable runtime resources, including superseded board art, duplicate loot-table paths, orphaned item models, and an unused sound registration. Compatibility registrations and save-facing legacy IDs remain untouched.
- Restored the Journal Collection icon after the cleanup audit exposed its dynamically constructed resource path; the Collection tab no longer renders as Minecraft's missing-texture tile.
- Split every special-item description into short translated tooltip lines, keeping Merchant's Seal, the Roadwarden Horn, and the other redesigned items readable across smaller windows and higher GUI scales.
- Made the current player position unmistakable on both route maps. The full map keeps its larger cyan player marker even before a home node is registered, while the minimap uses the matching icon and preserves live X/Z coordinates when its compact footer cannot fit every network statistic.

## 2.1.0 - Prosperity & Prestige

Release date: 2026-07-29

### New features

- Added `Prosperity & Prestige`, a new long-term Crown sink that begins after the matching village projects are complete. The Apiary, Forge, Market, Pasture, and Road Watch each have three permanent ranks: `Foundation`, `Established`, and `Legacy`, priced at `6`, `12`, and `24 Crowns`.
- Each branch now changes the economy instead of only filling a progress bar. Apiary, Market, Pasture, and road-related Pilgrim goods receive up to a `15%` discount; the Forge also discounts permanent route upgrades; and the Road Watch lowers recurring route-incident chance by up to `9` percentage points.
- Added prepaid Pilgrim commissions. An invested Market can order any currently unlocked Pilgrim good for its normal discounted price plus a rank-dependent `3/2/1 Crown` fee. The order is delivered on the first Pilgrim visit after the next dawn, so rare rotations can be planned without making the traveling merchant irrelevant.
- Added five paid village services: a three-journey Road Patrol, a `+15` Survey Report for road quality, an Emergency Recall for stranded caravans, a Village Festival that boosts the next three repeatable quest payouts by `25%`, and a rank-gated Guild Ceremony that boosts the next three freight payouts by `25%`.
- Added a ten-piece prestige collection. Five permanent caravan liveries can be applied to any installed route and keep NPC outfits, full-map lines, and minimap colors synchronized. The Guild Banner, Mapmaker Crest, Market Pavilion, Watchtower Pennant, and final Guild Hall Trophy provide visible long-term milestones up to all `15` prosperity ranks.
- Added a persistent economy ledger for total currency earned and spent, Pilgrim purchases, commissions, services, investments, collection pieces, total prosperity ranks, and remaining Festival or Ceremony bonuses.
- Added a dedicated five-tab Prosperity board with `24` new pixel-art icons, visible investment prices, shared Crown/Silvermark wallets, and an admin test setup for quickly previewing the complete economy.
- Added clearer quest guidance: locked entries explain their exact requirements, multi-stage work reveals one meaningful step at a time, and restrained sounds distinguish acceptance, progress, stage completion, and final rewards.
- The Questmaster now announces genuinely new Daily, Weekly, and Story work once in chat. Complete English, German, and Spanish text and matching wiki guidance are included.

### Bug fixes and improvements

- Fixed inventory-backed quest turn-ins across story, Daily, and Weekly content. Every fixed multi-item bundle is now fully validated before anything is removed, and a claim cannot complete unless all required items are still available for consumption.
- Standardized completion behavior: pure action Daily and Weekly quests auto-complete, while item-consuming Daily and Weekly quests, all Story chapters, and Special commissions wait for an explicit Questmaster claim. Progress events no longer remove delivery items.
- Audited every visible Daily, Weekly, Story, and Special objective against its live tracker and turn-in code. Quest text now distinguishes fresh actions from supply deliveries and hybrid hand-ins, all three languages use the actual authored targets, pure deliveries explicitly allow stored or traded goods, and the wiki matches the same lore and mechanics.
- Rebuilt `The Silent Forge: The Master's Edge` as a sequential six-stage commission: five distinct villager books, four freshly crafted Iron Armor pieces, four flexibly assigned protection enchantments of any level, a freshly crafted Diamond Sword, Sharpness of any level, and the final five-piece hand-in. Enchanted-book trades now read stored enchantments correctly, including Sharpness V, and an upgrade recovery pass recognizes qualifying books still carried by players whose active chapter was affected by the old tracker.
- Extended clear stage progression to every other genuine production chain. `Bakehouse Help`, `Meal from the River`, `Smelting for the Smithy`, `Harvest for the Village`, `Smith's Week`, and `Ledger And Notices` now reveal one dependency stage at a time, advance automatically, ignore processing performed before its prerequisite, and reserve the final item removal for the Questmaster hand-in. Independent bundles such as mixed bakehouse stock remain parallel instead of receiving an artificial order.
- Normalized the German localization to standard German orthography. Remaining Swiss-style `ss` forms such as `Strasse` and `weiss`, plus malformed earlier substitutions such as `BaÃ¼n`, `NeÃ¼`, and `qÃ¼stmaster`, now use the correct `ÃŸ`, umlauts, or original vowel sequence.
- Fixed `The Failing Harvest`: chapter 1 now counts the actual Wheat and Potato item yields from mature crops instead of one point per block, then requires and consumes `16 Wheat` and `8 Potatoes`; chapter 2 likewise requires and consumes its `3 Honey Bottles` and `1 Honeycomb`.
- Audited every active crop-yield quest and moved `Kitchen Supplies`, `Bakehouse Help`, `Harvest for the Village`, and `The Failing Harvest` onto one mature-crop item-yield path. Multi-item Potato and Carrot harvests now credit the full collected stack, Fortune-compatible drops remain accurate, immature crops grant no progress, and verified right-click-and-replant harvests avoid double counting.
- Fixed normal mature Wheat, Potato, and Carrot harvests at the source. Village Quest now captures Minecraft's exact, already-randomized crop stack when `Block.popResource` spawns it, before item-entity event order or pickup delay can lose the association. This credits the real yield without restoring one-point-per-plant progress; the short-lived entity matcher remains as a compatibility fallback.
- Compacted the tracked-quest turn-in warning. Completed inventory requirements are omitted, only genuinely missing item names and counts remain red, and all tracker content wraps within a fixed readable width instead of stretching the background across the screen. The same behavior covers Daily, Weekly, Story, and Special turn-ins, including the five-item Silent Forge bundle.
- Preserved the red missing-item warning color after the compact tracker wraps the message into plain display lines.
- Colored completed numeric objectives dark green in the tracked-quests HUD. A line turns dark green only when every visible `current/target` pair on that line has reached its target.
- Fixed Fortune-sensitive mining progress, including `The Silent Forge: Cold Hearth`. Tracked Coal, Raw Iron, Redstone, Raw Gold, Diamond, Lapis, and Amethyst progress now uses Minecraft's exact generated block-resource stack instead of a separately randomized loot prediction; the item-entity path remains as a compatibility fallback.
- Cleared completed or locked quests from the Quest Board category badges, so a finished Weekly no longer leaves a misleading `1`, and moved the Weekly reset timer clear of the lower frame.
- Kept zero-badge Quest Board categories selectable whenever they still contain an entry. Completed Weeklies can therefore be reopened to review their completion state and see the next reset timer without restoring the misleading badge.
- Limited reset timers to their relevant Quest Board tabs. Daily and Weekly countdowns no longer leak into the unrelated Special/Relic view.
- Fixed the Story cooldown presentation. `The Questmaster Listens` no longer contributes a misleading `1` badge, its zero-badge Story tab remains selectable, and the footer now shows the live countdown until the next story.
- Made every primary Village Quest board responsive to Minecraft's automatic GUI scale. Journal, Quest Board, Pilgrim Trader, Caravan Ledger/Route Office, and Prosperity now keep a consistent centered footprint between a maximized window and fullscreen instead of expanding to nearly the entire display; hover, scrolling, buttons, and map dragging use the same transformed coordinates.
- Moved terrain-map texture cleanup onto the client render thread when leaving a world, preventing the wrong-thread texture-release warning that could appear during disconnect or shutdown.
- Polished the board after a native fullscreen client review: long commission prices now wrap cleanly in the detail card, all ten economy-ledger rows remain visible, and route selectors sit clear of the lower wood divider in Services and Collection.
- Standardized currency presentation across the Journal, Pilgrim Trader, and Prosperity board. Crown and Silvermark item icons with compact amounts now live in the upper-right wood header, replacing long parchment text such as `500 Crowns 5 Silvermarks` that could clip at the edge.
- Re-centered the Journal and Pilgrim Trader coin displays inside their wooden headers, with separate offsets so both wallets sit naturally clear of the brass corner at the responsive board scale.
- Aligned the Prosperity wallet with the accepted Journal header position, moving both currency icons and amounts into the center of the wooden header and clear of the brass corner.
- Made Prosperity and the full Caravan Ledger map behave as Journal subpages: Prosperity's `Done` button and the map's regular close action now return to the Journal, while starting a route survey still closes directly into gameplay.
- Centered the five Prosperity navigation icons and Collection row art, moved the Pilgrim `Rumor` control into the upper-left wood header, and shifted Journal/Prosperity `Done` buttons clear of the brass corner. Every scrollable primary board now uses one generated brass, oak, and teal double-arrow handle instead of the former narrow bar.
- Improved the unreleased new-player Weekly guard. `Market Week` now appears only when the player can afford the three cheapest currently unlocked Pilgrim goods, rather than using the earlier one-Crown approximation. Invalid unaccepted offers migrate automatically; accepted Weeklies and their progress remain untouched.
- Existing worlds upgrade without a destructive migration. Completed projects and routes immediately expose the appropriate economy branches, while every new rank, commission, service, collection unlock, and livery persists normally.

## 2.0.2 - New Player Weekly Eligibility (superseded by 2.1.0)

Release date: not published

- This initial candidate kept `Market Week` out of the Weekly rotation below one Crown. Its save-safe offer replacement is retained in `2.1.0`, while the eligibility check now measures the cost of three actual unlocked purchases.

## 2.0.1 - Quest Board Frame Hotfix

Release date: 2026-07-21

- Fixed the compact Quest Board rendering only a `392 x 220` crop of its `416 x 234` background texture. The complete wood and brass frame is now scaled into the intended window, restoring the missing right and bottom edges without making the interface larger.
- Closed the transparent inner wood seams along the Pilgrim Trader's upper-left and left frame, and centered both footer labels vertically; the white exit hint also has additional left padding so it no longer touches the border.

## 2.0.0 - Roads Between Villages

Release date: 2026-07-19

- Restored the one-time inventory tutorial pointer for the Journal. Fresh players and existing installations upgrading to this build receive one clear animated pointer, and the same guidance follows the normal bookmark, the status-effect-safe top-right placement, or the compact `J` compatibility fallback.
- Fixed the rare case where the Journal needed two clicks after navigating from it to another Village Quest board. Inventory controls now request an idempotent open, normal closing explicitly clears the server state, and Journal navigation also clears stale state before opening the destination; the existing `/vq journal` toggle remains backward compatible.

### Licensing and packaging

- Adopted a mixed license for `2.0.0`: functional source code is now `LGPL-3.0-only`, while original Village Quest assets, narrative content, branding, and promotional material remain All Rights Reserved under the project licensing notice.
- Added the complete GPLv3 and LGPLv3 texts, preserved the historical MIT notice for already published releases and compatible carried-forward material, and documented third-party software and assets explicitly.
- Recorded the provenance of NPC and caravan artwork in the asset inventory; the current 26.3 artwork and author declaration are documented there.
- Updated Fabric metadata to advertise both the code and protected-asset terms, and embedded the complete licensing package into runtime and sources JARs.

### Unified interfaces and live navigation

- Limited every Pilgrim stock rotation to at most four offers. New spawns and Merchant's Seal rerolls use the four-offer cap, while Pilgrims loaded from older saves automatically trim a previously stored fifth offer instead of carrying it forward.
- Fixed the Pilgrim shop when more than four goods are available. The goods column now has a clipped four-row viewport, mouse-wheel scrolling, a proportional scrollbar, and matching visible-row hitboxes, so later offers no longer render or remain clickable through the footer. The redundant white merchant label in the upper-left header was removed, leaving the centered `Pilgrim Trader` plaque as the single screen title.
- Replaced the cramped Questmaster board with the same modular dashboard language as the Journal. The final `392 x 220` frame leaves a deliberate strip of the world visible even at large GUI scales; dedicated Daily, Weekly, Story, and Special icon tabs drive a separate quest list and a spacious scrollable detail card, while accept, claim, cancel, rewards, reset timers, locked entries, and the multiplayer party drawer remain available without text touching painted borders.
- Added four independent `32 x 32` Questmaster category assets: a daily sun seal, weekly calendar, story scroll, and special relic. Their brass, parchment, teal, and dark-outline pixel treatment matches the existing Journal icon family and keeps the screen extensible without baking navigation into one background image.
- Unified the exterior treatment of every primary UI. Journal, Questmaster, Pilgrim, Caravan Ledger, and Route Office now share the same restrained world shade and one runtime-rendered panel shadow: a faint ambient edge surrounds the frame while a broader soft falloff anchors it toward the lower right. The asymmetric generated shadow mattes and the earlier doubled code-side edges were removed from the board textures.
- Polished caravan identity and lifecycle handling on the `26.2` reference line. Each of the five routes now owns one consistent outfit/color family shared by every merchant in that caravan, the full map, the minimap, and route-card accents; a new muted-violet fifth skin completes the set.
- Removed visible caravan rubber-banding during ordinary travel. Followers now regroup through navigation, hard route recovery waits until it is off-screen, and pausing a route repeatedly sweeps every loaded owner/route-tagged merchant or attacker instead of trusting a single runtime group. Periodic cleanup also rejects mapped duplicates that are not members of the current caravan, preventing stale traders from accumulating.
- Improved Caravan Ledger management: route rows show compact running/paused indicators with short hover help, long route tooltips wrap to a readable width, route text sits clear of its borders, the full-map tabs move together beyond the upper-left brass corner, the Route Office guild/day summary is right-aligned below its divider, and destinations can be renamed from the ledger or with `/vq routes rename <1-5> <name>`.
- Normalized the German localization to real UTF-8 umlauts instead of player-facing `ae/oe/ue` substitutions, with a small curated set of obvious `ÃŸ` spelling corrections. Added `design/normalize_de_umlauts.ps1` as a deterministic maintenance check for later ports.
- Rebuilt the main client interfaces as one coherent Village Quest visual system: dark oak framing, warm parchment, muted brass controls, and restrained teal navigation accents now carry across the Quest Board, Pilgrim shop, Journal, Caravan Ledger, and live minimap.
- Corrected the modular layout pass after full-size client review: parchment cards now preserve thin corners and borders instead of stretching them into the text area, Questmaster details use safer inner margins, and the Pilgrim title and compact wallet remain centered and clear of the brass corner. Added admin-only Questmaster and Pilgrim UI test commands for repeatable GUI-scale and translation checks.
- Replaced the Journal's long tutorial-page flow with a compact five-tab dashboard for home, quests, trust, legacy, and guidance. Its cards expand only when needed, keep the important next step visible, and retain direct Map and Questmaster shortcuts.
- Simplified the Journal home page's `Where to go next` guidance in English, German, and Spanish so it only directs players toward available Questmaster work; the redundant instruction about expanding cards was removed and must stay removed when this 26.2 UI layer is ported.
- Replaced the abstract ledger grid with a real top-down terrain view sampled from already loaded client chunks. The full map and corner minimap now show recognizable rivers, forests, roads, villages, the player, route lines, caravans, and incidents without force-loading world chunks; surveyed terrain remains remembered for the current play session.
- Removed the full-map render bottleneck by baking the sampled terrain and its illustrated details into a cached dynamic texture instead of issuing thousands of individual rectangles every frame. The ledger map can now be dragged with the left mouse button, defers terrain resampling until the drag ends, and documents that navigation in English, German, and Spanish.
- Softened the heavy black area outside every unified board: the world tint remains restrained, boundary-connected dark matte pixels are transparent, and the shared runtime shadow supplies a lighter ambient rim with lower-right depth while the wooden frames and internal ink remain crisp.
- Verified CTOV structure-tag compatibility through the shared `#minecraft:village` tag and hardened the living-villager check to use each village's real structure footprint. Large ChoiceTheorem settlements can therefore register without being mistaken for an abandoned vanilla-sized village, while zombie or genuinely empty CTOV villages remain rejected.
- Refined the route-map tooltips and marker hierarchy so villages, caravans, incidents, and the player remain readable when several markers share the same area. The configurable `,` shortcut and `/vq routes minimap` continue to toggle the live corner view.
- Added four deterministic medieval caravan outfits so a traveling group no longer looks like three copies of the same merchant.
- Tightened ordinary caravan formation behavior: followers avoid leaf and powder-snow routing, event stops use the leader's facing when no movement vector exists, and merchants that collapse into the same space are separated onto safe nearby footing.
- Hardened the older `Shadows on the Trade Road` rescue convoys as well: encounters now require a broader stable footprint, never accept partially spawned merchant groups, and recover merchants that fall far below or outside the encounter area.
- Added current real-client UI captures to the repository-level `mod-previews` upload set. The accepted UI/reliability layer was subsequently ported to both maintained target lines for the shared `2.0.0` candidate.

### Trade Guild, rewards, and long-term progression

- Added the `Village Trade Guild`, a five-rank long-term progression built from route count, road quality, resolved incidents, and completed freight contracts.
- Added a rotating board of up to three daily freight contracts. Players assign one to a route, load the requested cargo, and complete it on that route's next arrival; long routes, matching specializations, and a Trade Office increase the payout.
- Added six route specializations (`general`, `provisions`, `forge`, `livestock`, `courier`, and `guarded`) and six permanent Silvermark investments: reinforced wheels, lantern crews, weather covers, escorts, insurance, and trade offices.
- The `Market Charter` now opens the ledger, map, and one provisional route much earlier. Completing `The Empty Caravan` and its `Caravan Yard` expands that network to the full five routes and enables recurring incidents.
- Rebalanced route economics around installed path length, security, and quality. Purposeful detours are now paid for, ordinary route income has network-wide daily limits, and offline proceeds wait in a capped trade-office escrow until the owner returns.
- Route incidents are now limited to one active event per player network, no longer mark a route dangerous merely by starting, occur less often on high-quality/fully upgraded roads, and grant tiered rewards based on difficulty and distance. The first full-network incident remains a guaranteed tutorial.
- Added long-term reputation Mastery levels beyond `200` reputation. Mastery is capped at five per track and unlocks a second daily reroll after three combined Mastery levels rather than stacking unlimited raw power.
- Added `/vq daily reroll`, `/vq routes guild`, `/vq routes contracts`, contract accept/supply actions, route specialization, and route upgrade commands. The ledger map now shows guild rank, daily earnings, route specializations, and installed upgrades.
- Added the `Roadwarden Horn` at `200` Monster Hunting reputation. It posts one daily road watch that prevents the next non-tutorial incident and points the Wayfinder toward live route trouble on later uses.
- Improved the other long-term relic loops: sneak-use of the `Shepherd's Flute` now holds nearby animals in place, while the completed `Merchant's Seal` prioritizes unlocked collectibles the player has not bought before.
- Reworked quest experience into bounded level-bar rewards that remain worthwhile at both low and very high vanilla levels. Normal Dailies grant `1.5/3/4.5` bars, normal Weeklies `5.25/6/6.75`, Pilgrim tiers `3/4.5/6`, story chapters scale up to `7.5`, and the Forge Charter adds another `0.75` bar; light/heavy repeatable profiles still adjust their payout.
- Raised daily wallet rewards to `3/6/12` Silvermarks, changed `Fresh Finery for Your Companions!` from one recolor to a tuned multi-recolor objective, and made every Pilgrim combat offer include an Overworld-safe choice plus a second alternative.
- Repriced all large Pilgrim supply bundles individually, reduced the excessive Provisions Satchel baseline and jackpot odds, raised the underpaid Forge/Market/Pasture story rewards, and accepted gold or diamond horse armor in the `Restless Pens` finale.
- Village-project bonuses now apply consistently to the chapter that unlocks them instead of only some reward types seeing the newly completed project.
- Expanded `/vq admin routes testsetup [player]` with all five specializations, multiple upgrade states, a rank-five guild test profile, contract access, and enough wallet funds to exercise the remaining investments.
- Completed a full native-client polish pass on the `26.2` reference line for the expanded network: all five routes, map tooltips, guild commands, contract loading and arrival, specialization/refit, upgrades, the Roadwarden Horn, daily rerolls, reputation Mastery, low- and high-level XP rewards, and save/reload persistence were verified together.
- Freight contracts now complete on their assigned arrival even after ordinary route income has reached its daily network cap. The reputation admin parser also accepts `monster_hunting` and `monster-hunting`, and the English specialization result no longer repeats the word `freight`.
- Existing saves now receive a one-time progression backfill on login: players who already unlocked the `Market Charter` or `Caravan Yard` receive a missing `Caravan Ledger`, and players who already reached `200` Monster Hunting receive a missing `Roadwarden Horn`. Persistent claim flags and inventory checks prevent repeated grants.

### The roads between villages

- Added the six-chapter late story `The Empty Caravan`, which follows the aftermath of `Shadows on the Trade Road` through an abandoned wreck, a trail of clues, village witnesses, a player-chosen amnesty or justice plan, a bait-caravan defense, and the rebuilding of the roads between villages.
- Completing the new story unlocks the permanent `Caravan Yard` village project and the `Caravan Ledger`, creating a new trade-route endgame rather than ending the road storyline at one final battle.
- Players can register villages and maintain up to five persistent trade routes. Routes continue their journeys without force-loading chunks, make deliveries, earn route income, improve from successful intervention, and can be paused or removed from the ledger map.
- Added persistent route surveying for genuine player-built detours. A route can hold up to `48` marked bends or anchors; the map, virtual travel distance, road-quality sampling, event targets, and visible caravan navigation all follow the installed line instead of a forced straight connection.
- Active routes now materialize as named three-merchant caravans when players are nearby. They visibly travel toward their destination, favor suitable player-built road surfaces, and disappear safely back into the persistent simulation outside observation range.
- Hardened physical caravan travel against ravines, dense forests, blocked routes, and restart leftovers. Groups now choose broad hazard-free footing, keep their formation together, detect failed movement, recover toward the installed route, and fall back to the unloaded simulation after repeated local pathfinding failure instead of remaining trapped forever.
- Road-event caravans now identify their incident directly above the lead merchant, ordinary caravans no longer fill the landscape with permanent nameplates, and solo incidents can only be completed by the route owner.
- Expanded the parchment-style trade-route map for five compact route rows, waypoint polylines, survey/install/cancel controls, and a guarded two-click route-removal action alongside caravan positions, direction, security, road quality, earnings, and emergencies.
- Added a live corner minimap for the trade network. Its configurable default `,` key and `/vq routes minimap` both toggle a real-time view of the player, registered villages, installed route lines, nearby/background caravans, and active incidents; the full ledger map now also gives hover details for caravan and player markers.
- Village registration now requires both a generated village structure and at least one living normal villager nearby, so abandoned or zombie villages cannot silently become trade destinations.
- Roads now matter mechanically: path blocks, gravel, cobblestone, stone bricks, planks, slabs, and lighting improve route quality, while better routes move faster and earn more.
- Added eight recurring road situations: broken wheels, injured pack animals, washed-out bridges, false distress calls, hungry travelers, road tolls, missing couriers, and storm camps.
- The `Wayfinder's Compass` now automatically selects dedicated targets for route emergencies and `The Empty Caravan` investigations.
- Added `/vq routes`, `/vq routes register`, `/vq routes remove <1-5>`, and the `/vq routes survey ...` workflow. `/vq admin routes testsetup [player]` now creates a complete five-route surveyed test network with two live event scenarios; `/vq admin routes reset [player]` removes that route data again.
- Added `/vq admin routes testevent <1-5> <event|clear>` so every recurring caravan situation can be forced independently during QA.
- Hardened caravan and ambusher placement in dense or uneven terrain. Physical groups now search nearby safe surfaces, and a false-distress event can no longer complete successfully when no attackers were actually spawned.
- Polished the new interfaces after an in-client QA pass: route-event help wraps into a compact tooltip, and active story chapters now show a disabled `Still Working` action instead of an empty button area.
- A focused five-route client pass confirmed survey start, waypoint marking, installation, command removal, and guarded map removal; it also tightened the compact row layout and extended the second-click removal window to `30 seconds`.

### Compatibility and maintenance

- Farming quests now recognize successful mature-crop harvests from compatible right-click-and-replant mods, including the event flow used by `RightClickHarvest`. Holding bone meal during that harvest no longer loses progress, while merely clicking a ripe crop still grants nothing.
- Updated the journal, project overview, item reference, complete-reset cleanup, English/German/Spanish localization, and maintainer documentation for the new caravan systems.

## 1.22.8 - Reliable Resets And Cleaner Sessions

Release date: 2026-07-17

- The complete admin reset now also clears quest parties, invites, shared sessions, and reconnect-grace state, so old multiplayer data cannot return on the next server shutdown or restart.
- `Restless Pens` now shows both finale requirements correctly in English, German, and Spanish: the gathered bell call and the required Diamond Horse Armor.
- Player-bound journals, trackers, Questmaster screens, and relic hints now clean up on disconnect, while every transient cache, including late-road encounters, resets at server start and stop so stale session state cannot carry into later worlds.
- Repository checks now build all three maintained Minecraft lines from the root and verify JSON, translation keys, placeholders, and directly referenced localization entries before release artifacts are produced.

## 1.22.7 - Shard Bonus Daily Tracking Fixes

Release date: 2026-07-01

- Fixed action-based `Daily` quest tracking for shard bonus quests, so `Autumn Harvest` and the other event-driven dailies now progress correctly when accepted through the `Questmaster` shard offer.

## 1.22.6 - Quest Tracking Fixes And Questmaster Hover Preview

Release date: 2026-06-23

- Fixed `Fresh Finery for Your Companions!` so the quest now completes from the real successful `Wolf` and `Cat` collar recolor path again instead of a fragile early interaction callback.
- Fixed successful hive-harvest progress tracking for the `Questmaster`, so `The Failing Harvest` chapter 2 and related bee quests now advance on real honey-bottle and honeycomb harvests again.
- Fixed sheep-based quest progress tracking so `Wool Weaver`, `Stall and Pasture`, and `Restless Pens` chapter 2 now count only real successful shearing events and no longer depend on the fragile early entity-use hook.
- Realigned all `The Failing Harvest` chapter targets with the shipped quest text again: `16/8` crops, `3/1` hive goods, `6/4` baked goods, and `2/4` trade proof.
- `Questmaster` descriptions now open in a larger hover preview so long quest text can be read without enlarging the whole board.
- Project-gated `Pilgrim` wares now wait for completed village-project progress consistently again, so `Village Ledger Plaque` and `Village Ledger Desk` no longer leak into the shop before the first real village project is finished.
- Ported the maintained `Village Quest` stable line onto Minecraft `26.2` and shipped it as the first public `26.2` release.
- Updated the modern dependency stack to Minecraft `26.2`, Fabric Loader `0.19.3`, Fabric API `0.153.0+26.2`, Fabric Loom `1.17.12`, and Gradle `9.6.0`.
- Adapted the `26.2` port for the new wool collections, client GUI screen API, knockback helpers, and moved entity classes/packages so the line compiles cleanly again on the latest mappings.

## 1.22.5 - Quest Parties, Variety, Localization, And Client Compat

Release date: 2026-05-14

- The multiplayer quest-party batch is now fully promoted into a stable release on the modern line: dedicated-server quest parties, clickable chat invites, restart-persistent shared sessions, `10 minute` reconnect grace, and shared `Daily`, `Weekly`, core `Story`, and normal `Pilgrim` combat-contract progress now ship as part of the main release.
- The `Questmaster` now has a dedicated brown party button on shareable quests, party management stays hidden on singleplayer or integrated worlds, and the journal keeps its `Questmaster` shortcut visible on every page instead of only the first one.
- Repeatable `Daily`, `Weekly`, and `Pilgrim` quests now use stored `light`, `normal`, or `heavy` target profiles with matching reward scaling, and the non-`Shadows` story arcs plus repeatables now avoid the old obvious stack and half-stack requirement numbers.
- The story follow-up cooldown between completed `4`-chapter arcs was reduced from `3 hours` to `1 hour`.
- A full Spanish `es_es` localization now ships on this line as well, with the original translation provided by `Lutte` and the missing newer quest-party strings and placeholder fixes filled in.
- The reported `Bendable Cuboids` and `MTGCard` client conflicts were addressed directly on this line: humanoid quest NPCs now use a safer held-item renderer when needed, the old inventory journal overlay can disable itself safely, the inventory keeps a small fallback `J` journal button, and the journal/admin journal screens now avoid the crashy arrow and `GuiGraphics` compatibility paths in the reported combo.

## 1.22.1-beta.3 - Multiplayer Quest Party Beta

Release date: 2026-05-14

- Ported the `1.21.11` multiplayer quest-sharing beta batch to `26.1.2`, including dedicated-server-only quest parties, clickable chat invites, and `/vq party ...` commands for `show`, `invite`, `accept`, `decline`, `leave`, `disband`, and shared daily/weekly/story/pilgrim offer acceptance.
- The `Questmaster` UI now exposes the same party drawer on shareable `Daily`, `Weekly`, and core `Story` entries, including current members, invite candidates, and direct invite/leave/disband actions; the party toggle now sits as a dedicated brown button above the right quest header panel and remains hidden on singleplayer or integrated worlds.
- Shareable `Daily`, `Weekly`, core `Story`, and normal `Pilgrim` combat-contract flows now support pooled progress, pooled turn-in where applicable, explicit chat offers for late joiners, `10 minute` disconnect grace, and restart-persistent party and shared-session state on `26.1.2`.
- Repeatable `Daily`, `Weekly`, and `Pilgrim` quests now roll and persist synced `light`, `normal`, or `heavy` target profiles on this line as well, scale their numeric rewards to match that profile, and avoid obvious stack or half-stack target counts; the non-`Shadows` story arcs also received the same authored irregular target numbers.
- The journal now keeps its `Questmaster` shortcut button visible on every page instead of only the first page on `26.1.2`.

## 1.22.0 - Shadows On The Trade Road And Admin Reset

Release date: 2026-04-24

- The Fabric Loader dependency was bumped to `0.19.2` on both maintained lines.
- The modern `26.1.2` line now also uses Fabric API `0.146.0+26.1.2`.
- The modern `26.1.2` line now includes the new late `Questmaster` arc `Shadows on the Trade Road`, ported from the `1.21.11` implementation into the Mojang-mapped codebase.
- The new road-defense arc appears after `Watch Bell` as a locked story entry and unlocks after `3` completed `Pilgrim` combat rumors.
- That arc adds village rumor gathering, village-aware interview tracking, a toolsmith compass calibration step, nighttime caravan rescue encounters, a courier handoff chapter, and a larger final convoy defense with new `Caravan Merchant` and `Traitor` entities.
- Late-road encounter balance uses staggered `3`-second wave pulses with up to `2` hostile spawns per pulse, a `16-26` block hostile spawn ring, `5`-second initial `Glowing` on each wave hostile, and `3` final-wave `Traitor` elites.
- Caravan encounter anchors reject water and other non-solid footing, escaped raiders leash back into the ambush area, and the last `1-2` remaining enemies get delayed `Glowing` markers so hidden mobs cannot stall the quest.
- Caravan merchants now have `45` hearts, roughly `1/3` of each convoy can weakly defend with wooden swords, and convoy spawn spacing avoids overlap glitches.
- Active rescue and final-convoy quest status lines now show how many hostile mobs remain in the current encounter.
- The `Wayfinder's Compass` gained story-bound modes for `Caravan Distress` and `Guild Convoy` while the late trade-road arc is active.
- New admin helpers were added for the late-road batch: `/vq admin story shadows unlock`, `/vq admin story shadows testrescue`, and `/vq admin story shadows testfinal`.
- A new admin command, `/vq admin reset complete`, now wipes the saved Village Quest state for every player, including wallet, reputation, story/project progress, special quest data, pilgrim contracts, cooldown state, live quest sessions, and spawned Village Quest NPCs.
- Villager talk objectives now speak back with context-sensitive lore lines in `Market Rounds`, the villager-facing `Market Road Troubles` chapters, and the new `Shadows on the Trade Road` rumor steps instead of progressing silently.
- Villager, toolsmith, and courier dialogue lines were retuned toward a more medieval low-fantasy tone in German and English.
- `Questmaster` and `Pilgrim` screens can now also be closed again through the player's current inventory keybind.
- The `Wayfinder's Compass` now keeps a chunkier pixel-art outer ring while preserving the original readable inner dial and cardinal letters.
- Remaining Wolkensprung extraction scripts, templates, comments, and leftover lang keys were removed from this line.
- README and wiki command/install notes were refreshed for the current dependency stack and admin surface.

## 1.21.1 - First-Use Journal Onboarding And Minecraft 26.1.2 Update

Release date: 2026-04-10

- Village Quest has been updated for Minecraft `26.1.2`.
- The Fabric API dependency was bumped to `0.145.4+26.1.2`.
- The current modern line now lives in the renamed `26.1.2` folder, and README/wiki install docs were refreshed to match the new jar and path names.
- The inventory journal tab now shows a one-time first-use hint with a small arrow in the inventory until it has been clicked once.
- After opening the journal, the `Questmaster` button on the first page now also gets its own one-time guided highlight.

## 1.21.0 - Pilgrim Shop Expansion And Story Cooldown Update

Release date: 2026-04-09

- The pilgrim wallet header now expands its coin spacing so multi-digit `Crown` and `Silvermark` counts no longer overlap the icons.
- Pilgrim shop prices were raised sharply across the full catalog with a central `3x` pricing pass.
- Story wallet rewards were reduced to `70%` of their former values so main-story completion no longer funds the shop as quickly by itself.
- Player and admin commands now also live under the new roots `/villagequest ...` and `/vq ...`.
- The old direct roots such as `/questadmin`, `/questmaster`, `/dailyquest`, `/wallet`, `/reputation`, `/journal`, and `/questtracker` were removed, so commands now start only with `/villagequest ...` or `/vq ...`.
- Journal help pages, clickable chat actions, tracker hints, README notes, and command docs were updated to use the new `/vq` command structure.
- The inventory journal tab now also opens the journal through `/vq journal`, and the remaining live command links were checked so they match the new root structure.
- The `Merchant's Seal` hover text was shortened in English and German so it fits more cleanly in inventory tooltips.
- The first Pilgrim shop-overhaul slice added `Road Camp Kit`, `Village Ledger Desk`, `Apiary Supply Crate`, `Smithing Supply Rack`, `Market Stall Kit`, `Pasture Tack Bundle`, and `Watch Post Kit` as new themed bundle wares.
- `Apiary Charter Plaque` was rebuilt into a real wall-mounted decorative plaque block with depth, custom front art, and proper block placement instead of a flat hanging item.
- The first plaque follow-up fixed wall placement, restored the proper localized item name, and removed the visible transparent border artifact from the front texture.
- The second plaque follow-up restored a visible wood backing/frame, forces wood particles for breaking, and adds a second loot-table path safeguard so the plaque should drop back as an item reliably.
- A second custom-art shop batch added `Village Ledger Plaque`, `Forge Charter Plaque`, `Market Charter Plaque`, `Pasture Charter Plaque`, and `Watch Bell Reliquary`.
- The temporary standing decor experiment was rolled back, so `Pilgrim Trade Chest`, `Milestone Marker`, and `Weathered Signpost` are no longer part of the active unreleased batch.
- The pilgrim now offers a broader premium wave of decorative custom heads, including barrels, shelves, utility pieces, and plushies.
- Decorative custom head wares now cost `5 Crowns`, and each pilgrim can offer at most one of them per visit.
- The `Skeleton Plushie`, `Zombie Plushie`, and `Creeper Plushie` now unlock only after completing their matching Pilgrim combat contract once.
- Decorative custom head items now use proper English and German item names plus short hover lore, so bought heads match the shop presentation more cleanly.
- `Apiary Charter Plaque` now uses the same full plaque artwork style as the later charter plaques so the whole series reads more consistently.
- Plaque and reliquary wares now cost `3 Crowns 5 Silvermarks`, and their shop text plus item lore were shortened into cleaner trophy-style descriptions.
- Completing a full four-chapter village story now starts a real `3 hour` cooldown before the next story appears, and the `Story` tab shows both a waiting note and a live countdown timer during that pause.
- The shared plaque block model now adds a consistent outer wood frame across the whole plaque/reliquary line, so the series reads more uniformly in-world and in inventory.
- Pilgrim detail prices now shrink to stay on one line, so mixed-currency prices such as `3 Crowns 5 Silvermarks` no longer collide or wrap awkwardly.
- Plaque art was downscaled to a chunkier raster size, and `Starreach Ring`, `Merchant's Seal`, plus `Shepherd's Flute` were reduced to `32x32` item textures for a more Minecraft-like look.
- Legacy compatibility junk items such as the old mini blocks, test items, and decorative leftovers were removed from the active registry, and the remaining coin item IDs now use English registry paths: `legacy_copper_penny`, `silvermark`, and `crown`.
- Bundle quantities were adjusted explicitly so `Bed`, `Spyglass`, `Book and Quill`, and `Lectern` now use the intended `1x` counts without a global bundle rule.
- All multi-item pilgrim bundles now use the same price as the `Provisions Satchel`, so satchels, kits, crates, desks, and similar bundle wares stay aligned.
- Pilgrim shop payloads now also shorten long decor-head profile names on `26.1.1`, so custom-head offers no longer risk a packet-encoding disconnect when opening the trader.
- Pilgrim offer locking now blocks both reputation-gated and village-project-gated wares correctly, including direct-buy paths.

## 1.20.4 - Quest Balance And Systems Update

Release date: 2026-04-03

- Daily, weekly, story, and special quests received a broad balance pass across the full `26.1.1` content set.
- Story rewards were normalized by chapter and several story chapters were redesigned or expanded:
  - `The Silent Forge` now includes a much larger mining/smithing ramp and a full enchanted sword-and-armor finale.
  - `Market Road Troubles` now leans harder into crafted ledgers, named professions, and a large village bell finale.
  - `Restless Pens` now pivots its third chapter into horseback exploration and its finale into a herd-and-horse-armor readiness check.
- Special quests were expanded:
  - `Merchant's Seal` now separates villager trading, villager buying, and pilgrim buying requirements.
  - `Shepherd's Flute` now uses breeding plus taming objectives for `Wolf`, `Cat`, and `Parrot`.
  - `Apiarist's Smoker` now tracks bee breeding and crafted honey blocks and consumes all required hive goods at turn-in.
  - `Wayfinder's Compass` now also requires mined `Lapis Lazuli` alongside `Redstone`.
- Tracked mining drops were expanded so `Raw Gold` and `Lapis Lazuli` count correctly with the same self-earned mining logic.
- Pilgrim offers are now single-use per spawned pilgrim: once bought, that offer stays unavailable until a new pilgrim appears.
- The admin wallet commands no longer print duplicate chat feedback when an admin adjusts their own wallet.
- English and German quest texts were updated to match the new objectives and progress labels.

## 1.20.3 - Minecraft 26.1.1 Hotfix Update

Release date: 2026-04-03

- Village Quest has been updated for Minecraft `26.1.1`.
- The Fabric stack was refreshed to the latest stable loader and Fabric API builds for `26.1.1`.
- Internal release files and documentation were refreshed for the `26.1.1` line.

## 1.20.2 - Story Turn-In And Painting Fixes

Release date: 2026-04-01

- `The Failing Harvest` now truly requires and consumes the final `Bread` and `Baked Potato` turn-in items.
- `The Silent Forge` received several hand-in fixes:
  - chapter 2 now also consumes the required `Iron Ingots`
  - chapter 3 now only accepts fresh undamaged crafted tools instead of also taking used ones
  - chapter 4 now recognizes bought `Sharpness` enchanted books reliably again
- The `Surveyor's Compass` netherite pickaxe hand-in was tightened as well so only undamaged tools count.
- Custom `Village Quest` paintings now preserve their correct custom item when broken instead of turning back into a normal vanilla painting.
- `Questmaster` summon placement now scores nearby spawn spots by both horizontal and vertical distance so indoor summons stay closer to the player's actual floor.
- Interacting with the `Questmaster` now refreshes his full 30 second despawn timer so he does not vanish immediately after closing the UI.
- The `Magic Shard` item texture was reduced from the old oversized render to a smaller, more vanilla-like icon.

## 1.20.1 - Minecraft 26.1 Update

Release date: 2026-03-30

- Village Quest has been updated for Minecraft `26.1`.
- The inventory journal bookmark now renders more cleanly again.
- `Smoke over Blackstone` now shows its real objectives directly instead of the old unclear wording.
- Several delivery quests now check and consume all of their listed hand-in materials consistently again.
- `Smelting for the Smithy` now labels its ingot progress more clearly as `Iron Ingots`.
- Many daily, weekly, story, and pilgrim quest texts were cleaned up for clearer progress labels and more consistent item wording in both English and German.
- Several gathering, mining, and shearing quests were updated:
  - self-earned progress is tracked more reliably
  - `Fortune` bonus yield now counts properly where it makes sense
  - several hand-in quests now truly require their materials again at turn-in
- Relevant hand-in quests now show a clear red hint when progress is finished but the required turn-in items are no longer in the inventory.

## 1.20.0 - Village Stories Foundation And Progression Clarity Rework

Release date: 2026-03-29

- The `Questmaster` received a major `Story` expansion with four visible village storylines:
  - `The Failing Harvest`
  - `The Silent Forge`
  - `Market Road Troubles`
  - `Restless Pens`
- New permanent `Village Projects` were added:
  - `Village Ledger`
  - `Apiary Charter`
  - `Forge Charter`
  - `Market Charter`
  - `Pasture Charter`
  - `Watch Bell`
- `Market Rounds` was added as a second trade-focused daily.
- `Story` now unlocks after the first normal daily, while `Special` unlocks after the first real reputation gain.
- Relic quests now feel more like earned follow-up commissions because they are tied to both reputation and story progress.
- Village progression was split more clearly:
  - the `Questmaster` focuses more strongly on village-core work
  - late dangerous road jobs were moved toward the `Pilgrim`
  - `Watch Bell` now unlocks automatically once the four village-core stories are completed
- The `Pilgrim` was streamlined:
  - `Roadmarks for the Compass` is now a one-time special contract
  - later on, there is exactly one dangerous road rumor per day
- The `Wayfinder's Compass` was expanded into a staged relic with `Home`, `Field Bearings`, and `Roadmarks`.
- Quest rewards were changed from raw XP values to direct level gains.
- The journal, quest tracker, Questmaster UI, Pilgrim UI, and NPC presentation all received a major polish pass.
- Many smaller progress, turn-in, and UI issues were cleaned up.

## 1.19.5 - Quest Progress Hotfixes

- Villager trade quests now count reliably again, even when results are taken quickly with `Shift`-click.
- The anvil step of the shard quest is now tracked more reliably as well.
- `Pet Collar` became stricter and now only counts real recolors on the player's own tamed wolf or cat.

## 1.19.4 - NPC Self-Defense Update

- The `Questmaster` and `Pilgrim` can now defend themselves when attacked by players.
- Both gained warning lines, combat lines, and visible weapon behavior.
- Killing the `Questmaster` now gives the attacker a personal summon cooldown.

## 1.19.3 - Furnace Quest Hook Fixes

- Furnace-based quests now count correctly again, even when finished items are taken quickly from the output slot.
- Several cooking and smithing quests now properly consume their turn-in items.
- The `Provisions Satchel` was upgraded into a better travel reward.

## 1.19.2 - Inventory Compat Follow-Up

- The journal bookmark now sits more naturally on the inventory edge again.
- A better fallback was added for mods that use status-effect sidebars.

## 1.19.1 - Questmaster And Inventory Polish

- The `Questmaster` can now appear more sensibly in caves and underground bases.
- Breeding quests now count real animal pairs more cleanly.
- The journal access in the inventory was rebuilt into an animated bookmark tab.

## 1.19.0 - Reputation Expansion Batch

- The new `Monster Hunting` reputation track was added.
- Four monster-hunting dailies were added:
  - `Zombie Cull`
  - `Skeleton Patrol`
  - `Spider Sweep`
  - `Creeper Watch`
- The relic quests `Apiarist's Smoker` and `Surveyor's Compass` were added.
- Relic unlock thresholds were raised to `200` reputation.
- `Surveyor's Compass` later evolved into `Wayfinder's Compass`.
- Special and relic items were presented more clearly in the journal and UI.

## 1.18.0 - Weekly Quest System

- The weekly quest system was introduced.
- Seven weekly quests were added:
  - `Harvest for the Village`
  - `Bakehouse Stock`
  - `Smith Week`
  - `Stall and Pasture`
  - `Market Week`
  - `Night Watch`
  - `Road Warden`
- Weeklies were integrated into the Questmaster, journal, and quest tracker.

## 1.17.5-1.17.2 - Questmaster And Pilgrim UI Hotfixes

- Several UI passes improved text, buttons, scrolling, timers, and the overall layout of the `Questmaster` and `Pilgrim`.

## 1.17.1 - Guaranteed First Magic Shard

- The first completed quest now always guarantees one `Magic Shard`.
- After that, the normal shard chance applies again.

## 1.17.0 - Questmaster UI V2 And Decline Removal

- The `Questmaster` received its second major board UI.
- Daily accept and cancel flow was simplified.
- The old decline lockout was removed.

## 1.16.9-1.16.1 - Questmaster UI Polish Cycle

- The first Questmaster UI received many layout, tooltip, scrolling, and presentation improvements.
- The `Questmaster` no longer despawns while someone still has the UI open.

## 1.16.0 - Questmaster UI Foundation

- The old chat-only `Questmaster` interaction was replaced with a real quest window.
- The `Daily`, `Weekly`, and `Special` structure was established.

## 1.15.7-1.15.1 - Merchant's Seal Stabilization

- `Merchant's Seal` was stabilized and later made usable with the wandering trader as well.

## 1.15.0 - Relic Questlines Pack 1

- The first two relic questlines were added:
  - `Merchant's Seal`
  - `Shepherd's Flute`

## 1.14.0 - Reputation Unlocks And Pilgrim Progression

- Reputation gained clearer unlock thresholds.
- The `Pilgrim` began tying offers to player progress and reputation.

## 1.13.0 - Village Reputation Foundation

- The first four reputation tracks were added:
  - `Farming`
  - `Crafting`
  - `Animals`
  - `Village Trade`

## 1.12.9 - Leather Daily Removal

- The leather daily was removed from the active quest pool.

## 1.12.8-1.12.2 - Inventory Journal Button Rollout

- The journal received its first direct button in the inventory.
- Position, art, and stability were improved several times.

## 1.12.1 - Journal Player Command Overhaul

- The journal was reorganized and its player command overview was improved.

## 1.12.0 - Quest Progress Feedback And Tracker

- Quest progress now appears directly in the action bar.
- Milestone feedback and the quest tracker were added as well.

## 1.11.7-1.11.5 - Starreach Ring Texture Iteration

- The `Starreach Ring` received multiple art and polish passes.

## 1.11.4-1.11.1 - Secret Shard Quest Debug And Fix Pass

- The hidden shard quest and its cache behavior were made more robust.
- The `Magic Shard` text was shortened.

## 1.11.0 - Secret Shard Quest And Starreach Ring

- The hidden quest `Whispers of the Shards` was added.
- The `Starreach Ring` was introduced as its reward.

## 1.10.2-1.10.1 - Magic Shard Bonus Daily And Daily Reopen

- `Magic Shards` can now unlock an extra daily on the same day.
- Dailies can be reopened later on the same day instead of being lost immediately.

## 1.10.0 - Questmaster NPC Replaces Quest Block

- The old quest block was replaced by the summonable `Questmaster`.

## 1.9.15-1.9.14 - Magic Shard Introduction

- The `Magic Shard` was introduced.

## 1.9.13-1.9.10 - Release Cleanup And Command Pruning

- Standard daily rewards were streamlined toward wallet currency and XP.
- Old release leftovers and unnecessary commands were cleaned up.

## 1.9.9-1.9.1 - Pilgrim Economy And Presentation Polish

- The `Pilgrim` received departure and respawn timers plus several presentation improvements.

## 1.9.0 - Painting Size Rebalance And Two-Currency Overhaul

- The wallet economy was rebuilt around `Silvermark` and `Crown`.
- Pilgrim paintings and prices were rebalanced.

## 1.8.2-1.8.0 - Painting Expansion And Currency Naming Cleanup

- More Pilgrim paintings were added.
- Sizes, prices, and currency naming were cleaned up.

## 1.7.8-1.7.1 - Pilgrim UI And Trade Polish

- The Pilgrim trade screen received several layout and readability improvements.

## 1.7.0 - Pilgrim Trader

- The traveling `Pilgrim` merchant was introduced.

## 1.6.2-1.6.0 - Digital Wallet And Journal Basics

- Coin items were replaced by the digital wallet.
- Wallet display and early journal basics were added.

## 1.5.10-1.5.8 - Wolkensprung Split

- `Wolkensprung` was split out of `Village Quest` into its own separate mod project.

## 1.5.7-1.5.1 - Daily Admin, Balance, And Selection Polish

- Daily testing tools, balancing, and rotation logic were improved.

## 1.5.0 - Daily Wave 2

- Five more action-based dailies were added:
  - `River Meal`
  - `Autumn Harvest`
  - `Smith Smelting`
  - `Stall Breeding`
  - `Village Trading`

## 1.4.4-1.4.1 - Project Continuity And Cleanup

- Project continuity helpers and early cleanup work were introduced.

## 1.4.0 - Daily Wave 1

- The first action-based dailies entered the game.

## 1.3.1-1.3.0 - Daily Refactor And Reset Command

- The daily system was restructured.

## 1.2.1-1.2.0 - Compatibility And Localization

- Early compatibility and localization work was added.

## 1.1.2-1.1.0 - Early Daily-State And Peace-Armor Cleanup

- Early quest-state and text cleanup was implemented.

## 1.0.5-1.0.1 - Early 1.21.11 Compatibility Fixes

- Early compatibility issues from the first `1.21.11` line were fixed.

## 1.0.0 - Baseline

- Baseline release on Minecraft `1.21.11`.

## Journal-only reference follow-up (sources; package pending)

- Recompose Journal Home around the approved V3 reference: six labeled navigation
  targets, an open-book title medallion and ivy, a larger journey landscape,
  four illustrated shortcuts, the real next quest, scrollable active quests and
  a Guild Chronicle panel. Add new generated sprites with recorded originals.
- Use fine gold-edged paper and petrol primary actions only within the Journal.
  Preserve quest priority, live Atlas nodes/panning, villages/trust/history,
  cancellation, gated map/prosperity access and the old statistics in Guide.
- Existing unreleased.28 JARs do not contain this follow-up. A new numbered test
  package awaits revision approval; new Minecraft visual acceptance is NOT RUN.

## Market and Questboard V3 families (sources; no new package)

- Add two Imagegen design references matching Journal V3, plus the separate market
  illustration and generation provenance. Reuse V3 ivy, lantern, paper and petrol.
- Recompose Market into aligned goods/stock/owned/buy/sell columns, two wallets,
  a paginated inline price-detail panel and fixed feedback/refresh controls.
  Clicking goods changes the price explanation; Escape closes directly.
- Add labeled quest categories, illustrated list rows, a larger scrolling detail
  area, readable state badges and a distinct primary action. Preserve real
  objectives/rewards, party controls, trust access and timer explanations.
- Correct the preview tour's active/locked Accept availability. Live quest
  actions remain server-owned. Existing unreleased.28 packages predate this work.
# A World That Remembers – laufende Entwicklung

- Reale Marktbesuche können von anwesenden Wirten und Lageristen erwähnt werden.
  Händler beantworten freiwillige Fragen zu Heimat und tatsächlichem Restbestand.
  Bekanntschaft wird erst nach zugestelltem Gespräch gespeichert. Vergangene
  körperlich bestätigte Besuche werden ausdrücklich als vergangen benannt.

- Neue persönliche Erkundung „Die Zeichnung hinter der Theke“ mit einem
  stabilen Wirt, geprüfter bestehender Ruine, aktiven Beobachtungen,
  dauerhafter eigener Skizze und Rückkehrgespräch.
- Vorhandene Versorgungskrisen mit tatsächlichen örtlichen Stimmen und
  Journalerklärung verbunden. Krisengespräche zählen erst nach Zustellung;
  geänderte gemeinsame Verträge sperren veraltete Entscheidungen.
