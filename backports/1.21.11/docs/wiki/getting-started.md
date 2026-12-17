# Getting Started

## Install

Use Minecraft **1.21.11**, Java **21**, Fabric Loader **0.19.2+** and Fabric API
**0.141.3+1.21.11**. Put Village Quest and the matching Fabric API JAR in `mods`.
Multiplayer needs both mods on the client and server. Village Quest versions must match exactly, including the Unreleased revision. Back up your world before updating.

## Your first session

The bakery Daily lists the wheat to harvest, the bread to craft after harvesting,
and the wheat and bread to hand in. Existing supplies count toward hand-in.

1. Use `/vq questmaster` and choose one of the three short introductory Daily quests.
2. Complete it and claim its smaller reward, including a choice of eight bread or two Silvermarks. Story quests and Village Welcome now open; new normal Daily offers wait until the next Daily cycle.
3. Keep helping the village; your first real reputation gain opens Special quests.
4. Open the Journal with J or `/vq journal`. Visit Quests for objectives and records, Journey for your next milestones, World for known settlements, and Chronicle for past events. The Questmaster still offers and receives quests in person.
5. Accept **A Place at the Table** to begin [Living Kingdoms](living-kingdoms.md).
   You can prepare the Council Seat before earning Trust. For an existing village,
   earn Trusted, select that village at its Council Seat and request a mandate.
   Follow the furnishing checklist, confirm the building and choose your story target.
   Founding your own settlement remains a separate option.

The first story is visible as a locked preview before your first Daily. Completing
an ordinary Daily opens it; no Weekly is required. The Journal's next step uses
your saved village contact, Trust and chapter evidence. If the welcome village
is confirmed deserted, it explains the replacement-contact action at another
inhabited village's Notice Post. Unknown or unloaded villages are not declared lost.

The Journal opens directly. Its golden cog or `/vq settings` opens optional
[settings](configuration.md); existing preferences and progression are retained.
World options require owner/operator permission. Personal presentation is yours.

Choose **Journey** on the Journal overview to see the paths through village
quests, expeditions, kingdoms, guild work and hall projects. Select an active
entry to open the existing quest details. Locked entries show what you need
next, and undiscovered expeditions give a hint. You can pause supported personal
story chapters in the quest details. Resume there before turning in the chapter.
The chapter keeps its story slot while it is paused.

## Completing quests

After Village Welcome, open the Notice Post's **Village help** page. Accept one
task, then deliver 16 ordinary overworld logs (mixed species allowed), deliver
16 cobblestone, or harvest eight ripe wheat, carrot, potato or beetroot plants
inside that village after acceptance and report back. Harvesting does not consume
another crop bundle. Two different tasks can be completed in the same session;
they do not use the normal board's daily limit. Each adds one local completion.
At most two different starter tasks pay a personal reward in total: the actual
material value plus two Silvermarks, or two Silvermarks for harvesting.

Cancel clears the unfinished task and its harvest progress, preserving completed
tasks and payment records. If your Welcome village is confirmed abandoned, a
valid Notice Post in another village offers **Choose this village**. This explicit
replacement keeps completed Welcome, or requires three new local greetings if
Welcome was unfinished. Old village trust stays there. Small rebuilding tasks
stop at Trusted/two local completions; spent starter prizes never pay again.
Client and server must use the same Village Quest build for the new board format.

After a [personal restart](commands-and-admin.md#personal-restart), the short introductory Daily can be played again when the normal Daily allowance is free. It pays its smaller LIGHT base reward and offers eight bread or two Silvermarks. Completion consumes the current normal Daily allowance and opens Village Welcome; further normal offers return next cycle. A reset preserves an already paid cycle and all bonus/weekly limits. One-time story and tool payouts remain recorded.


| Wording | What to do |
|---|---|
| Mine, harvest, craft, smelt, breed | Perform the action after acceptance. Stored items do not replace fresh work. |
| Bring, deliver, provide | Carry the full requested bundle when claiming; stored or traded goods can count. |
| Action and delivery | Complete the fresh action, then carry the complete bundle. |

Pure action Daily/Weekly quests finish automatically. Deliveries, Story chapters
and Special commissions need their final hand-in at the Questmaster. Take items
out of chests and shulker boxes first. Supported party deliveries can pool the
participating inventories. The complete bundle is checked before it is consumed.

## Controls and rewards

- `.` toggles the quest tracker; `,` toggles the unlocked minimap.
- Press `J` to open the Journal at Quests. Select a quest in the list and scroll its detail pane independently with the mouse wheel or Page Up and Page Down.
- The tracker enables when you accept a quest and rotates pages when needed. Gold highlights the current objectives. Bars show counted progress and green ticks mark completed objectives.
- Independent material requirements appear together, so you can gather them in any order. Completed materials stay marked until the bundle is ready. Sequential actions show the next step. Pin a quest to keep its requirements together when they fit; very small HUDs page through the full list.
- Click a quest's red X twice to cancel; the first click only arms confirmation.
- `/vq wallet` shows coins: **10 Silvermarks = 1 Crown**.
- Choose an earned gift now or use Later/Escape and collect through `/vq rewards claim`.
- Story and Special unlocks, map access and tools still require actual progression.

## What comes next

The older core stories unlock permanent charters and tools. **Market Road Troubles**
opens one provisional route; **The Empty Caravan** expands this to five.
The Pilgrim handles optional road work rather than village-core quests.
After Watch Bell and three Pilgrim combat rumors, **Shadows on the Trade Road** opens.

Daily resets normally occur at 06:00 server time; Weekly resets at Monday 06:00.
Owners can instead choose 1/7 Minecraft-day cycles. Completed story arcs normally
have a one-hour pause. See [Core progression](core-progression.md),
[Stories](stories-and-projects.md) and [Configuration](configuration.md).
