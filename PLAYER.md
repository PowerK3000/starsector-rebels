# Rebels 0.3.0 | Field guide

New here? Start with the [one-page walkthrough](QUICKSTART.md). Keep enough supplies for your return trip. A struggling cell may have fighters but no supplies or heavy armaments to equip them.

## The first three months

Open Intel and select the Rebels tag. Your movement appears as **Rebels** until you found it. Wars add front reports and ground battles. The first three monthly updates are a grace period (six in a campaign begun before this version). Regular grievance events, cell bills, construction progress and monthly resets for local actions begin on the fourth update. A network you found early waits too: it recruits, builds and collects nothing until then.

Rebels adds nothing to the port menu. Everything goes through what the game already has: a meeting in a bar or a Nexerelin agent order founds a cell, the world's **Cell Leader** in the comm directory runs it, black-market sales arm the rebels, a government official takes aid for the garrison, and Intel shows the accounts. Worlds below size 3, official quest markets and systems, hidden colonies, pirate factions, the Sindrian Diktat, the Lion's Guard and player holdings are excluded.

**Former Insurgent.** This background on Nexerelin's new game screen starts you with your old cell, hidden on a world whose people are already unhappy: its Loyalty starts at 60% or lower. Seventy fighters, forty heavy armaments and some supplies are waiting with the cell. Up to twenty marines come aboard, as many as you have free berths for, and the rest wait with the cell too. An Intel entry and a marker on the planet show you where to go. The government there starts out less friendly to you.

## Loyalty

Every eligible world has one **Loyalty** figure, 0 to 100%: the share of its people loyal to the government (high = loyal, low = backing the rebels). It belongs to the world, not to any movement, and every screen shows it the same way, as *Loyalty N%*. Hover it anywhere for the thresholds.

| Loyalty | What happens |
|---|---|
| 68% or below | A local movement organizes and opens its underground network. Black-market sales and aid to either side start to count, and the government starts to respond with concessions, counterinsurgency or a crackdown. |
| 65% or below | The movement goes public: the **Political unrest** condition appears on the world and pulls nearby worlds of the same owner. |
| 45% or below | Unrest reduces stability by 1 (a civil war reduces it by 2). |
| 36% or below for three months | Civil war starts, if a conflict slot is free. |

**What moves it.** A grievance lowers Loyalty by 9 and starts a campaign of up to 24 months that keeps pushing it down. Every month local pressure (shortages, occupation, low stability, unrest next door) pushes Loyalty down and good government pushes it up; a prior Reform settlement raises Loyalty by 0.8 a month. A world where you keep a cell loses a little Loyalty each month from your nearby cells on worlds at 65% Loyalty or below. Once Loyalty drops to 68% or below the government answers: concessions cut rebel backing by about a fifth (raising Loyalty), counterinsurgency cuts it by about a sixth (raising Loyalty), and a crackdown that backfires lowers Loyalty by 7. Rebel aid lowers Loyalty by 8; aid to the garrison cuts rebel backing by a fifth and civilian relief by a tenth (both raising Loyalty). A Counterinsurgency agent raises Loyalty by 22 and exposes rival networks. A leadership crisis cuts rebel backing by a tenth (raising Loyalty), the end of a war cuts it to under a fifth of what it was (raising Loyalty), and conquest halves what rebel backing there was but costs the new owner 30 Loyalty.

**Who leads.** A local movement carries one platform, Reform or Independence, chosen when it organizes: a world with a former owner picks Independence, any other world chooses at random. Your cell and the local movement recruit from the same people. Whoever has more fighters sworn in leads the uprising; on a tie the local movement leads.

**Not every soldier will fight.** Only soldiers loyal to the government fight their own people. Loyalty is also the share of the garrison that turns out against an uprising, in raids by either side and in an assault underground, never less than a third. The rest stay in barracks and return to duty afterward. Invasions from outside still meet the whole garrison. Ground defenses, military bases and high stability still make a garrison far stronger, so fortified worlds are the hardest to win.

**Fighters.** Loyalty decides how many people are willing to fight. The Depot sets how many you can keep, the Rallying Point and the port how quickly they join, and the Training Center how well they fight. At 50% Loyalty and full preparation, the willing crowd is roughly a match for the soldiers a lightly defended world sends against it; at 0% Loyalty the crowd is twice as large. The crowd does not grow with ground defenses or military bases, so a fortified world is harder to take.

| World size | Willing at 50% Loyalty | Willing at 0% Loyalty |
|---|---:|---:|
| 3 | 175 | 350 |
| 4 | 350 | 700 |
| 5 | 700 | 1,400 |
| 6 | 1,400 | 2,800 |
| 7 | 2,800 | 5,600 |
| 8 | 5,600 | 11,200 |

Each network can keep a third of the willing crowd, two thirds with one Depot level and all of it with two. Recruiting closes a tenth of the gap each month, plus a tenth more per Rallying Point level, as long as the network can carry the monthly bill (see *The monthly bill* below). Each Training Center level makes the uprising hit 15% harder in battle and turns militia into Insurgents, about 8% of them a month. If Loyalty rises enough that the willing crowd drops below what is already sworn in, some supporters who lost heart go home each month; committed field fighters are never touched.

## Nexerelin agents

Use a negotiator's local orders at an eligible world at peace and outside recovery. Check the displayed odds before committing. Detection can damage your standing.

- **Establish Local Presence** founds a cell without you being there. It is available where you have no cell yet, or only a sleeper cell. The base cost is 15,000 credits and the base duration is 30 days; the order screen shows its success chance (75% at base), and it can be detected (15% on success, 40% on failure), which costs 3 to 8 reputation with the owner. Success opens a cell with monthly upkeep and its underground network, lowers Loyalty by 15 and puts the network's Cell Leader in the world's comm directory.
- **Run the Local Network** needs a cell of yours and an agent on that world. It costs nothing and has no end date; while the agent holds it, the network runs itself (see *Who decides*).
- **Support Local Movement** requires an existing cell and Loyalty above 0%. It costs 40,000 credits at base and takes 45 days. Success lowers Loyalty by 15 to 25. Repeat while the world remains eligible.
- **Instigate Rebellion** needs no cell. Success lowers Loyalty by 15 to 25 points, scaled by the agent's level. If the world reaches the civil war threshold, the next monthly review can open a war when a slot is free.
- **Counterinsurgency** raises Loyalty by 22 on success where a local movement is organized or a civil war is running, and exposes rival movements' networks on that world without touching yours.

## Your Cell Leader in the comm directory

Every world where you keep an underground network lists a **Cell Leader** in its comm directory. Open the comm directory while docked or in orbit and talk to the Cell Leader; each option appears only where it applies.

**Visit the underground.** Opens the network's colony screen (see *Visit the underground* below). Closing it returns you to the Cell Leader.

**Hand over credits or supplies.** Credits from your wallet and supplies into the hidden depot (see *Hand over credits or supplies* below).

**Give the network its orders.** Take direct control of a network that runs itself (handing it back takes an agent, see *Who decides*) and choose whether your movement fights for Independence or Reform. The aim counts for every world where you have a cell.

**Hand over arms or fighters.** A full load depends on the size of the world:

| World size | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|---|
| Marines or Gunmen | 40 | 60 | 90 | 135 | 200 | 300 |
| Heavy armaments | 20 | 30 | 45 | 68 | 100 | 150 |

The rebels take these from your cargo:

| Consignment | What the network gets |
|---|---|
| Heavy armaments | Heavy weapons, one for one. Each needs two marines to crew it |
| Marines | Marines in the network's reserve, for good |
| Gunmen | Fighters in the reserve, for good. They fight as Gunmen for two months, or one with a Training Center, then are Insurgents. They keep the experience they had |

Deliveries use available cargo up to a full load and the network's capacity. A consignment needs at least three tenths of a full load. A smaller load does less: how far a full load moves Control depends on the world (see the table under *Work*), and half a load moves half. It goes to your network in peace, otherwise to the network leading the rebels; with no receiving network the option is missing. Rebel aid costs 3 reputation with the owner. Before a war a full load lowers Loyalty by 8; in war it moves Control toward the rebels.

**Turn it into a sleeper cell.** Shown where you keep a cell and no war or ground battle is running there. A confirmation explains the result; **Back** or Escape returns to the Cell Leader. A sleeper cell costs nothing and does nothing: you stop paying its 750 credits a month, and it stops influencing local politics. Sympathizers stay, and the underground network keeps its fund, stores, facilities and reserve but waits: it earns, spends, builds, recruits and raids nothing until you wake the cell. A cell you can't pay for, or one whose war was lost, also becomes a sleeper cell. The Cell Leader stays in the comm directory with **Visit the underground** and **Hand over credits or supplies**. While the cell sleeps you cannot command the network's columns in a later ground battle. Waking it takes another Establish Local Presence order or a meeting in the bar, six months after you put it to sleep at the earliest.

Call with your transponder off: a fleet that is hostile to the world and broadcasting its identity gets no answer, the same as Nexerelin's own rebel contacts. The Cell Leader leaves the directory when an invasion takes the world over, and comes back when your network can be reached again. A Cell Leader who is your contact stays.

**Work.** Once a month you can take a job from a Cell Leader. They tell you what they have, and you ask about the one you want. The map shows where it is, with the pay, distance and days. The jobs: break rebels out of a prison, bring small arms or heavy armaments, take an organizer to a safe port, stop a prison transport or the garrison's pay convoy, play a recording over a comm relay, recover crates hidden at the edge of the system, or beat a captain hired to hunt rebel ships. Playing the recording sends a patrol after you. It pays. During a war a finished job and a full delivery move Control by these amounts, on either side. A bigger world moves less:

| World size | 3 and 4 | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|
| Finished job | 6 | 5 | 4 | 3 | 2 |
| Full load of marines, Gunmen or heavy armaments | 5 | 4 | 3 | 2.5 | 1.5 |
| 30 supplies or food | 3 | 2.4 | 1.8 | 1.5 | 0.9 |

Stopping the prison transport comes to one job's worth in all. In peace a finished job lowers Loyalty by 4.

**Work for the government.** A world with a rebellion has a **Commissioner for Public Order** in its comm directory. They have one job a month if the faction is at least Inhospitable toward you, even where you keep a cell (see *Two employers*): find a safe house, take a witness to trial, guard a prison transport, stop a ship bringing the rebels guns, bring Gunmen with an informer among them, bring back a ringleader hiding on another world, or bring food and supplies to hand out. A safe house can be found quietly with your marines, or by shutting the district, which needs nobody, pays less and costs 8% Loyalty. During a war a finished job takes Control from the rebels, by the table under *Work*, guarding the transport included. In peace it raises Loyalty by 4. The informer's share comes a month or two later, with a raid on the rebels. Relief raises Loyalty by 8, in war or peace, and takes no Control.

**The freighter and the shuttle.** A Cell Leader may ask you to beat a government supply ship before it lands. The cell's depot gets some of the supplies. They may also ask for a shuttle from another port. Rush the pad with your marines or pay the ground crew, then bring it back to be paid. The network's Exposure drops.

**Two employers.** You can work for the Commissioner and the Cell Leader on the same world. The game warns you before you accept. Finishing work for one side makes the other suspicious, and a quiet month helps. In the end one of them asks you outright. Tell the truth and that side stops offering work for half a year. A lie buys time. A second lie to the same side costs much more.

**Somebody you knew.** When you take an organizer to a safe port you see who they are, and you can tell them to keep the money. If the world they left later becomes a nation, they lead it and are listed in its comm directory. A free passage is remembered.

**Contacts.** Finish a job for a Cell Leader or an official and you can develop them as a contact, which uses one of the base game's contact slots. The game tells you when they have work. Suspending the contact stops the work until you resume it.

**Rumors.** In bars within 15 light-years of a war you may meet a deserter with guard rosters, a clerk with a convoy's schedule, somebody recruiting marines, a naval officer who wants to change sides, or an engineer selling ship plans. You can also report them.

**Government reactions.** Shipments, raids, jobs and black-market aid all count against you with the government you hurt. After a few months of steady help it sends a fleet after you. The record fades slowly.

## Small arms

**Small Arms** are crated rifles, traded across the Sector like any other good, at about 100 credits a crate. Heavy Industry and Orbital Works make them, and military bases, ground defenses and larger populations buy them. They are on the open market where they are legal, on military markets, and only on the black market of a faction that bans heavy armaments. They also turn up in salvage and freighter holds. A Cell Leader puts them in the network's own rack. Each month some of the crates go to militia, six fighters to a crate, and those fighters become Insurgents, with or without a Training Center. This stops once Insurgents and handed-over marines together are about a quarter of the reserve, or more with Training Centers. A gun run for a network with fewer than 50 marines asks for small arms instead of heavy armaments.

## Gunmen and Insurgents

**Gunmen** are hired fighters, sold in most ports at about 100 credits each. One is worth half a marine and takes one cargo space. They add their strength to your raids, share the losses, and fight in Nexerelin's ground battles as a unit of their own. They gain experience like marines do, but never pass Experienced.

**Insurgents** are the movement's trained fighters. They aren't for sale: a network makes them from its militia, or from Gunmen you hand to a Cell Leader, who train for two months, or one with a Training Center. They fight in the uprising as their own columns and climb the same ranks as marines, Regular to Elite, by training and by fighting. The ranks show in the tooltips of both.

## Unmarked Cargo

**Unmarked Cargo** is contraband with clean paperwork, at about 250 credits a crate. Every faction bans it. Pirate worlds, free ports and worlds with Stability below 4 pack most of it, larger worlds want it, and smugglers carry it between them. You can buy it on black markets and sell it two ways:

- **The open market** never sells it, not even in a free port, but takes it on the strength of its papers and pays about 25% more than the black market, tariff included. Half the sale counts toward the port's suspicion of you.
- **The black market** pays less, and only a quarter of the sale counts.

A port that sold you crates on either market in the last 60 days won't take any on its open market: carry them somewhere else. Patrols look past the papers one time in four. If one finds crates you lose them, and a further 3 points of standing with that faction.

## Black-market trade

A supply mission for a local movement sends its delivered marines, arms and supplies into that world's network. When no network can receive them, the delivery lowers Loyalty by 5 instead. Excess supplies are distributed locally after the depot fills.

Only the **black market** helps, and only the rebels. Selling marines, heavy armaments, supplies or small arms on a world's black market, where a war is on, Loyalty is 68% or below or you keep a cell (never during recovery or a ground battle), hands them to the rebels' underground: marines join its reserve, heavy armaments its heavy weapons and supplies its hidden depot and small arms its rack. Each unit counts at Nexerelin's own rates (marines 0.25, heavy armaments 0.5, supplies and small arms 0.1). Once a world's sales add up to 3 on a size 3 world (more on a bigger one, up to 23 on size 8), the rebels get that much aid that month (lowering Loyalty by up to 8 before a war, or moving Control toward the rebels in war, by no more than a full delivery on that world); until then, and while the month's slot is taken, the total is kept for later. A line in the trade screen reports what the underground took.

The goods are really handed over: they leave the black market's stock, so buying them back gives nothing to sell again. The underground takes only what it can use (marines up to the willing crowd, armaments up to one for every two of them, supplies up to the depot's room); the rest stays on sale and counts for nothing. A network that has gone to ground after a change of owner takes nothing. Your own network never takes a black-market sale, because the market has already paid you for the goods; the world's own local movement takes it instead if it keeps a network, and otherwise the sale counts for nothing. Hand goods to your own network through its Cell Leader. Selling on the open or military market helps nobody.

## Helping the government

To help the government instead, talk to an official with an administrative post (administrator, portmaster, base, station or outpost commander) and choose **"I can help keep order here."** It is offered where a war is on, Loyalty is 68% or below or you keep a cell (never during recovery or a ground battle), and is disabled if the owner is worse than Inhospitable toward you. Choose one consignment:

| Consignment | To the government garrison | To civilian relief |
|---|---|---|
| 30 supplies | Reinforcements for the next showdown | Reduces Damage in war, grievances in peace |
| Heavy armaments (20 to 150) | Reinforcements for the next showdown | - |
| Marines (40 to 300) | Reinforcements for the next showdown | - |
| 30 food | - | Reduces Damage in war, grievances in peace |

Choose supplies, heavy armaments or marines for the garrison, or supplies or food for civilian relief. Marines and heavy armaments take a full load that grows with the world, as above; a smaller one does proportionally less and needs at least three tenths of it. Supplies and food are always 30. Garrison reinforcements bank up to 500 and fight in the next uprising; they are not used in an assault underground. Before a war, garrison aid cuts rebel backing by a fifth and civilian relief by a tenth (both raising Loyalty). In war, garrison deliveries move Control toward the government by the table under *Work*, and 30 supplies or food for relief reduce Damage by 4.5.

**Relief through the Cell Leader.** During a war, a Cell Leader whose cell is not in hiding also offers **Give food or supplies to civilians**: 30 food or 30 supplies, for the same 4.5 off Damage as relief through an official. Nothing goes to your network. It moves no Control, costs no standing with the owner and uses the world's one delivery that month.

**The deterioration report.** When a war's Damage reaches 75% on a world that could be decivilized, Intel files the base game's **Deterioration** report for it, once per war. It says who on that world will take food and supplies. It is withdrawn when Damage falls below 70% or the war ends. It does not change the odds of losing the world.

**One intervention per world per month.** A delivery through the Cell Leader, a delivery through an official and black-market aid share the same monthly slot. It resets every month, including during the three-month grace period (six months in an older save).

**Your movement.** Your first cell opens movement setup, however you got it. Close dialogs and Intel, then unpause briefly to see it. The game's own faction name and flag window opens, and your movement shares your faction's name and flag. You can change both later by clicking the flag. If you close the window without choosing, open **Unnamed Movement** in Intel and choose **Choose a name and flag**, then close Intel and unpause briefly. Your movement starts out fighting for Independence; to change that, ask a Cell Leader to **Give the network its orders**. The Intel entry carries your movement's name and shows foreign grants, cell expenses, what you have handed over and the operating balance. It lists your regional cells with their **Loyalty** (lowest Loyalty first, plus civil war Control and underground markers).

**Cells.** There are two ways to get one. The Establish Local Presence agent order is one (see *Nexerelin agents* above). The other is the bar: on a world where Loyalty is 68% or below and you have no cell, a local in a dock jacket will offer to bring you in for the same 15,000 credits, with no agent and no chance of failure. The same limits apply (no war, no recovery, and a sleeper cell has to have waited six months). Every cell costs 750 credits a month from your wallet. If you cannot cover the whole bill, the cells you can't pay for become sleeper cells. Their networks keep everything they have, and another Establish Local Presence order or a meeting in the bar wakes them.

A liberated world's income stays with that world.

## What happens in a war

Three consecutive qualifying months at 36% Loyalty or below can start a war if capacity is available. At most three unblocked conflicts start concurrently by default. Nearby hostile powers may back the rebels. A war reads as two bars in the world's Civil War report: **Control** and **Damage**. Control shapes the forces at the showdown, and a ground victory decides the armed war. Only **100% Damage** triggers Fragmentation or Collapse (75–99% Damage yields Independence with heavy damage). A ceasefire returns the war to politics, and every war is settled by month 18. Recovery lasts 36 months. Reforms retain the existing owner. A world that wins Independence becomes a nation of its own, or joins the Independents if twelve nations already exist or `nations` is off. If Nexerelin blocks the transfer, the result is **Reform**.

## Reading a front

Each active front has one report under Rebels in Intel, named after the world (*World - Civil War*). It shows two bars and the war's clock (*Month 7 of 18*).

- **Control, 0 to 100%.** Read left to right from the government crest (0%) to the rebel leader (100%). The monthly rows say what moves it: **Low loyalty** (low Loyalty pushes Control toward the rebels; high Loyalty lets the government gain), **Security forces**, **Foreign backing**, **Common front and local command**, and **Momentum**, which pushes 6% a month toward whichever side holds most of the world (under 20% or over 80%). One more row tells what happened that month: a patrol ambushed, a bridge blown, a strike broken. The size of the swing is luck; the event is chosen to fit it. Many also change the world for a month, such as fewer patrols, a dead comm relay, dearer fuel or fleets arriving, and some fill or empty the rebels' stores. Point at the row to read all of it. `warEvents` and `warEventEffects` in `data/config/upa.json` switch the stories and their effects off. Past the middle (50%) the rebels can rise in the open. A war still open at month 18 ends in terms set by the bar: below 40% **Government victory**, 40% or more **Reform**, 60% or more **Independence** for a movement that fights for it.
- **Damage, 0 to 100%.** How much the world is suffering, marked in quarters: *Supply lines open* (0%), *Rationing* (25%), *Factories damaged* (50%), *Severe damage* (75%), and *Total ruin* (100%). Each full quarter costs five accessibility points; industry loses one unit of supply at 50% and two at 100%. At **75% Damage** (*Severe damage*) and **100% Damage** (*Total ruin*), the report warns that **100% Damage collapses unguarded worlds into ruin** (and protected worlds break apart instead), and at 75% warns that a rebel win brings **Independence with heavy damage**. At **100% Damage**, the final battle is brought forward, still with a month's warning (if no battle cooldown is active), and a rebel win that still leaves Damage at 100% after the battle triggers **Fragmentation / Collapse**. A civilian relief shipment removes 1.5 points per point of cargo value. Once the war is over, Damage recedes 4% a month, and each full quarter left at the settlement adds a point of recent unrest.

Keep an eye on merchant traffic. Civilian shipping losses count twice toward Damage.

What your movement fights for shapes how a war ends. It starts as Independence, and you can change it through the Cell Leader's **Give the network its orders**. Reform can keep a victorious rebellion in the host state when the side leading it stands for Reform and Damage is below 75%; from 75% to 99% Damage, even a Reform victory becomes Independence with heavy damage. Independence makes secession possible. Each cell costs 750 credits per month. With Loyalty at 85% or below during a war with a foreign backer, it can receive up to 1,500 credits per month if relations are nonnegative and the backer has money left after provisioning convoys. The accounts show cumulative receipts and upkeep from the fleet wallet. Keep enough credits to cover the entire month's expenses before grants arrive.

## Events during a war

Look up the local leader before choosing a side. A civic assembly seeks Reform and a sovereignty league seeks Independence; each movement keeps the platform it organized under.

The two bars decide what happens in a war. Each event appears as a row in the Civil War report, and you get a message when you keep a cell or network on the world.

- **Common front.** The first time Control reaches 60% in a war, rival rebel groups unite behind the leader. The rebels gain about 1% more every month until the leader falls or the war ends.
- **Foreign recognition.** When rebels with a foreign backer reach 70% Control, the backer recognizes them. A relief expedition follows from the fourth month of the war if the backer can still reach the front, and recognition opens the way to reunification.
- **Reserves defect.** Above 70% Control, with a foreign backer, the local reserve fleet may go over to the rebels.
- **Leadership crisis.** Six months running under 30% Control bring a vote of no confidence: a new leader, 2% of Control and a tenth of rebel backing lost (raising Loyalty), and the common front and recognition with them. Both can form again. Losing the volunteer command can cost the leader too.
- **Severe damage (75–99% Damage).** Any rebel victory at 75–99% Damage brings **Independence** with heavy damage (3 recent unrest points), even on a Reform movement or Reform player aim.
- **Fragmentation / Collapse (100% Damage).** Only **100% Damage** triggers Fragmentation or Collapse when the rebels win (or without ground wars). Unguarded worlds are decivilized, the same way the base game does it; guarded worlds break away to Independents (or fall back to Reform if transfer is blocked, while protected worlds keep their owner).

## The underground network and the uprising

Each cell runs a clandestine network beside the official government of its world: hidden books, safe houses and sworn fighters. It is not a colony, so it doesn't appear on the real market's industry list, change its population, count against your colonies or show in your monthly report.

### Visit the underground

Open the comm directory at a world where you keep an underground network, talk to the **Cell Leader** and choose **Visit the underground**. The game opens the real colony screen on the hidden side of that world, the same planet with the whole screen in black-market red and your movement's name on the banner. Close the screen to return to the Cell Leader. Stations open the same screen.

| On the screen | What it shows |
|---|---|
| Cover | Monthly exposure reduction. The display stops at 10 even when actual cover is higher. |
| Recruits | How many joined last month, where a colony shows Accessibility. A port raises it, as a spaceport raises Accessibility. |
| Loyalty | The world's Loyalty, where a colony shows Growth: the share of its people loyal to the government. Lower Loyalty brings more willing recruits. |
| Armed | How many of your fighters could march today. Below 100% the network is short of supplies; hover it for how many. |
| Reserve | The reserve. Hover it for how many have signed up, how many are willing, how many the Depot can keep and about how many join each month. |
| Exposure | What the security services know, 0 to 100%. |
| Upkeep/month | The whole monthly bill: fighters' pay plus facility upkeep. Hover it for what the bill is made of, what the fund holds and what households give. |
| Hidden stores | The network's armory, each row with its real count and shown once it holds anything: **Militia**, local volunteers in reserve (crew icon); **Marines** handed over, in the reserve (marines icon); **Insurgents**, trained and armed here, with their rank; **Gunmen** still in training; **Small arms**, crates waiting to be handed out; **Heavy weapons**, each needing two marines (hand weapons icon); and **Supplies**. Fighters committed to a battle leave the stores until the fighting ends. It updates as soon as an order or delivery changes the stores. |
| Cell Leader | The Cell Leader listed in the comm directory, with the same name and face. |
| Add facility | The build menu. Only network facilities are offered. |
| Facilities (bottom bar) | Facilities built out of the sites open, such as 2 / 3 (in place of the colony screen's Industries counter). Hover it for the members the next site needs. |
| Network fund (bottom bar) | The credits the network can spend, in place of your own. |

Hover the **Underground network** condition for the full books: fund, the monthly bill and what it is made of, stores, reserve, exposure, facility levels built, the current project, last month's report and recent transactions. The same figures are there if a row is missing from the Hidden stores column.

Hover Cover, Recruits, Loyalty, Armed, Reserve, Exposure or Upkeep/month for what the figure means and the network's numbers behind it; hovering **Loyalty** also lists the thresholds and explains that lower Loyalty brings more willing recruits. World size keeps the colony screen's own tooltip.

### Facilities

There are five facilities. Safe Houses keep the network hidden and the Rallying Point brings fighters in faster. The Training Center makes them better in battle. The Depot sets how many you can keep and what you can store, and the port brings in people and supplies from outside.

| Facility | What it does | First level: credits / supplies / months | Upkeep per level | Max level |
|---|---|---|---:|---:|
| Safe Houses / Stronghold | Keeps the network hidden. Cover 2, 6 and 10 at levels 0, 1 and 2. Each level gives a one-in-four chance of warning, which halves the raiding party's work, and makes a raid more dangerous for the raiders. The Stronghold also keeps three Broadswords and three Warthogs for ground battles. | 1,000 / 4 / 2 | 40 | 2 |
| Rallying Point / Clandestine HQ | Swears in the willing faster: another tenth of the gap to what the Depot can keep, each month. | 800 / 2 / 1 | 30 | 2 |
| Training Center / Combat Simulator | Each month 8% of the militia per level finish marine training and become Insurgents, until marines and Insurgents are 8% of the reserve per level. Fighters hit harder: +15% damage in battle per level. A fifth of battle casualties per level return to service. | 1,200 / 6 / 2 | 50 | 2 |
| Underground Depot / Hidden Arsenal | Keeps a third of the willing, two thirds at level 1 and all of them at level 2. Each level also stores more supplies. The Hidden Arsenal makes heavy weapons, up to one for every hundred fighters in reserve. | 1,000 / 8 / 2 | 40 | 2 |
| Smugglers' Dock / Ghost Port | Half again as many recruits each month, or 80% more at level 2. Lets a network that buys its own supplies buy more of them, and share spare supplies with sister networks that have a port. The traffic raises exposure by 2 or 3 a month, so a full network needs the Stronghold to stay hidden. | 1,000 / 6 / 2 | 40 | 2 |

**Marines and heavy weapons.** Every fighter who marches needs arms: one supply arms six, and a heavy weapon arms its own crew of two marines. In an uprising or sabotage a marine is worth about 3 militia, and a crewed heavy weapon about 19; in a raid a little less. A weapon without a crew stays in the store. Home production stops at the shares above; what you hand over, or what a raid steals, can go past them.

Trains run between the Depot and your other facilities. The Hidden Arsenal lays a second track, and a facility shut by a raid gets no trains until it reopens.

Each further level costs the first-level price times the new level and takes one more month. Hover a facility for its current price. All five at level 2 come to 15,000 credits and 78 supplies, for 400 credits a month in upkeep.

**Sites.** A facility needs a site, and sites open as the network signs people up, much as a colony's industry limit grows with its population. Members are everyone it has sworn in, in the reserve or in the field.

| Members | at the start | 40 | 100 | 400 | 1,000 |
|---|---|---|---|---|---|
| Sites | 1 | 2 | 3 | 4 | 5 |

How many can be willing depends on the world, so at 50% Loyalty a size 3 or 4 world ends with three sites, size 5 with four and size 6 or more with all five. An upgrade needs no new site, and a site once opened stays open whatever the losses. To change your mind, click a facility and shut it down: the site is free again and three quarters of what it cost returns to the network's fund and stores. A network kept from an older save keeps every facility it had.

**Building.** Choose **Add facility** and pick one, exactly like a colony. Click a built facility and choose **Upgrade** for its next level. Every build and upgrade is paid in full from the network fund and stores, never your wallet. **Add facility** shows what the network can spend, and the real price and upkeep of each facility. The network builds one thing at a time; extra orders are refused with the reason. Canceling a project returns the unbuilt share of what it cost to the network's fund. The confirmation shows only your wallet, which is never charged or refunded, so it reads zero; hover the facility to see what the fund pays, or what canceling returns to it. A refused order is taken straight back off the screen. Hidden stores and cover update after each order; if they ever lag, close and reopen the underground.

**Access.** An outside invasion suspends network access until that conflict ends. Official story worlds stay protected.

**Who decides.** A new cell takes your orders: you choose its projects and bring its building materials, local subscriptions are saved for construction, and incoming grants go to the fleet.

To let it run itself, send an agent to the world and give them the order **Run the Local Network**. It is free, has no end date and keeps the agent on that world. While the agent holds it, the network buys supplies and chooses projects, sets aside five months of upkeep, aims to afford its next project, claims part of incoming grants up to its budget and passes surplus funds to your neediest sister network. Aborting the order, dismissing the agent, losing the cell or choosing **Take direct control** puts the network back under your orders.

The Former Insurgent's old cell, and any network that already ran itself, keeps doing so without an agent. Once you take direct control of it, handing it back takes an agent too. The first press of **Take direct control** tells you this; the second does it.

### Hand over credits or supplies

Talk to the Cell Leader and choose **Hand over credits or supplies** to:

- **Hand over 5,000 or 25,000 credits** from your wallet. Recorded as *Handed to your networks* in your movement's accounts.
- **Hand over up to 30 supplies** into the hidden depot, as far as it has room.

Arms and marines from the Cell Leader or the black market go into local stores or the reserve. Each month the network collects a local subscription from households; the world's household pool is capped at 12% of gross income or the world's size cap (2,880 credits at size 3 and more on larger worlds) and shared across any networks on that world. Each network can save toward its budget plus a month of purchases. The subscription stops in a month with a raid. In peace it is collected in full from stability 4; below that, fear thins it until nothing is collected at stability 2 or less. In a war households keep giving as if stability were 4: the rebels collect in the districts they hold. While the network chooses its own projects it keeps what its budget lacks from your backer's money; the rest reaches your wallet as before.

**The monthly bill.** Each month the network pays one bill, in credits only: 1 credit for every fighter it has sworn in, in the reserve or in the field, plus each built facility's upkeep. Swearing a recruit in costs nothing up front; the monthly credit is the cost. Supplies have two jobs: building facilities, and arming fighters when they take the field. A network recruits only while it can carry the bill: three quarters of what households give, plus a fifth of its fund, must cover it. Credits from what you hand over, foreign backers, black-market aid and sister networks count through the fund. A month the network cannot pay stops construction and costs a tenth of the reserve; while its fighters are in the field it also costs 3% of Control.

### Raids and exposure

Exposure rises each month with activity, faster during a war and much faster under government repression. Cover takes it back down: Safe Houses add to it. Your own agents' counter-insurgency operations never touch your network; they raise Loyalty by 22, and they expose rival movements' networks on that world instead. Once a month a crackdown or a routine sweep can find the network, more often at high exposure. A raid seizes stores, kills fighters and can shut a facility. Nothing is built, given or bought that month. Exposure halves afterwards. Safe Houses may give warning, which halves the damage. When the world changes hands, the network goes to ground until the next month end and takes no money, supplies or build orders; the new owner's audit may find it. While another force fights over the world, such as a Nexerelin invasion, the network's month stands still.

### Optional systems

Every larger system has its own switch, and all of them are on. With LunaLib enabled, open its settings menu and pick Starsector: Rebels. Without LunaLib, close the game, change `true` to `false` in the mod's `data/config/upa.json`, and start it again; with LunaLib the menu's choice counts. The Alliance needs `nations`. The sections below describe the systems.

### Planning a raid

Networks raid in war, and the government raids back. Raids need 68% Loyalty or less on that world. In peace your own network raids only on your orders. Each network raids at most once a month and sends a third of its armed fighters. A raid shuts an industry for a while, or steals supplies and heavy weapons for the network. It costs fighters, adds unrest and exposure, and wears the garrison down, which helps a later uprising. The garrison recovers over the following months.

When you run a network directly, ask the Cell Leader to **plan a raid**. The game's own raid screen opens: pick targets for the teams you have and check the expected losses before you confirm. You can go from 25% effectiveness; a network left to run itself waits for 40%. A raid counts for the month you order it in.

A government raid can shut one of your facilities. It shows the usual *Disrupted* bar on the underground screen and does nothing until it reopens. An upgrade under way there carries on.

Pirate activity on a world hides the network and brings in extra supplies. A Patrol HQ, Military Base or High Command makes the government's hunt easier.

### When the war goes to the ground

During a civil war, a movement whose network holds enough fighters can rise in the open. Volunteers leave the reserve and take the field as local formations in a native Nexerelin ground battle against the government's garrison. The uprising and the political front are one conflict. Objectives taken and casualties move the Control and Damage bars in the front's report. Each uprising appears in Intel as a Nexerelin ground battle.

Militia, Insurgents, marines and heavy weapons fight as separate columns, with Nexerelin's own strength for each. These are not your marines, so they never enter your fleet, cargo or ground battle roster, and you can't disband them for rewards. Those in the field come home when the fighting ends, marines as marines, Insurgents as Insurgents, and heavy weapons that survive go back to the store. The fallen are recorded as losses. Training brings some of the wounded back, a fifth of the casualties per level.

In an uprising, some sites give a bonus to the side that holds more of them. The side that holds more of the ports moves 25% more troops. The side with more mines and factories deals 8% more damage. The side with more farms, shops and warehouses loses 10% less morale. A site still being fought over counts for nobody.

### Commanding the uprising

Both sides fight from prepared positions in an uprising, which reduces casualties for both, especially in small formations. Fighters on their home streets also break less easily: the uprising takes three quarters of the usual morale damage, while the garrison keeps Nexerelin's native rules. Contested sites still wear down troops. An uprising brings what it has: every equipped fighter marches when Control is at 50%, and fewer at low Control or heavy Damage, never under two. Those who stay home feed the monthly reinforcement waves. How strong that is against the garrison depends on Loyalty, the Depot and Training, not on a cap. When a column breaks with nowhere to fall back, about half its fighters slip back into the underground and return to the reserve when the battle ends. No minimum battle duration applies.

Open the uprising's ground-battle entry in Intel and go to **Units**. When your organization leads and has an active cell, each card represents a local column. Check its current objective, personnel and morale. Movement points come from the revolutionary side. The two card actions both lead to the destination picker. Select a site and confirm. With Nex's graphical map enabled you can also drag a deployed column onto a site. Field commanders command columns without orders. Orders resolve during the following ground turn.

The abilities page holds your aircraft, if the network has a Stronghold, and reports field support, which field commanders manage. You cannot spend fleet supplies on abilities or recruit, resize, disband or loot through this report. An NPC uprising is observation only. The map, field modifiers, combat log and help are still available.

When it comes is set by the final battle, described below. With `finalBattle` off, a showdown can come after one month at 50% Control or more, and is due in month three, or sooner if Control falls to 0% or Damage reaches 100%. Equipped fighters, Control and Damage shape the opening. Fewer than two equipped fighters means collapse. A local Reform movement that has never fought can negotiate instead when Control is at 50% or more.

Fourteen unchanged daily reports after the first, or day 90, bring a ceasefire. Held sites shift control. Politics resumes while the network rebuilds. Another uprising must wait six months. At 18 months an unresolved front outside combat reaches terms set by the Control bar: below 40% **Government victory**, 40% or more **Reform**, 60% or more **Independence** for a movement that fights for it.

### The final battle

A war builds toward one decisive battle. It comes in the sixth month, or sooner if Control reaches 80% or falls to 20%, or Damage reaches 100%. You get a month's warning. If a raid that month leaves the network with fighters but nothing to arm them with, the battle waits one more month. Control on the day decides what kind of battle it is:

- **50% or more: the uprising.** The rebels attack the government's sites, as above.
- **Below 50%: the assault underground.** Government troops, 40% of the soldiers who will fight their own people, attack the network's own facilities. Every armed fighter defends. Heavy weapons do a quarter less damage in the tunnels, on both sides. You can join either side with your own marines, though not against your own network: Nexerelin's usual controls then move your units, raise new ones and use abilities. Your marines come home afterwards. Field commanders command the network's own columns, even when it is yours.

**Defender bonuses.** In an uprising, the garrison takes 5% less damage with Ground Defenses and 10% less with Heavy Batteries, until the rebels take them. Underground, the network takes 5% less damage with Safe Houses and 10% less with a Stronghold until the government takes it, and loses 10% less morale. The Info tab of the battle lists what helps and hurts each side.

### The war in space

**Smugglers and suppression fleets.** Every few months of a war each side sends for help: smugglers with weapons and supplies for the rebels, or a suppression fleet with troops for the garrison. They are real fleets that fly from another world. One that arrives gains its side 4 Control; one that is beaten on the way costs it 4. You can attack or protect either. Smugglers who get through also bring Gunmen for the rebels, more on larger worlds.

**Pirates.** They move in as the government loses its grip. From 30%, 50% and 70% Control more and larger pirate fleets hunt in the system, and each step takes 5% off the world's accessibility. From 50% the nearest pirate base may send a raid.

**The battle for orbit.** From the fourth month, a movement with 45% Control or more may try to take the world's station, at most once in six months. Three to ten small fleets, more with higher Control, gather away from the world for about six days and then attack together. Patrols can break them up first, and you can fight for either side. If the station falls, Control rises by 8 and the uprising starts that day, with 25% more damage for the rebels. If the fleet is lost, Control falls by 6 and the network loses 8% of its fighters. The ships leave after 30 days.

**Prisoners and families.** Now and then the government ships captured rebels to a prison on another world, with a rebel pack waiting at the way out. Families of fighters leave too, with a patrol behind them. The odds are against the rebels, so it is worth 6 Control when they get their way and 2 when the government does. You can tip it either way. Freed prisoners join the network.

**Raiders and hunting parties.** From 15% Control rebel ships prey on the government's shipping, more of them as Control rises, and patrols go out to hunt them. From 45% a patrol may change sides and take its ships along, worth 2 Control.

**Rebel ships.** Some of the ships in rebel fleets are rough conversions of common hulls, marked (R). They are not sold anywhere.

**Mercenaries.** From 40% Control the government may hire a mercenary company for 75 days, and from 25% a network with 60,000 credits may hire one for 30,000. A company is worth 3 Control to whoever pays, and its employer loses that again if somebody beats it. Your own networks never spend your money on one.

**Refugees and bounties.** Badly damaged worlds send refugees to their neighbors for about eight months. Now and then some stay for good. The world that took them in gains **Settled refugees** and grows a little faster. From 50% Control a government may put a bounty on the pirates in its own system.

**Blockades.** The power that lost a world in battle may send a blockade within eight months. Nexerelin runs it.

### Peace talks and armistices

A war that has run for several months with a lot of Damage, or for a very long time, can bring both sides to the table while neither is winning. No new battle starts while they talk. Ask your Cell Leader or the world's administrator about it. You can pay to host the talks, which makes an armistice much more likely. You can also wreck them: your cell can strike the government delegation, or the government can have you arrest the rebels'.

An armistice lasts six months. Both sides keep their people and arms. Loyalty has to recover far enough before it runs out, or the war starts again from the same Control. The screen shows the figure and the chance. A stable world helps, and you can pay for rebuilding once a month. Your cell can break the armistice early.

### Neutral ground

In a larger uprising one or two civilian places start in nobody's hands. The first side to stand there alone takes it, and holding it keeps that side's nerve. Fighting over it adds to Damage.

### Hidden anchorage

Some wars have a concealed dock far out in the system. Your Cell Leader can mark it for you. Bring it supplies or heavy armaments and rebel ships keep working out of it, which pushes Control their way. You get a share. You can also tell the government where it is.

### Victors falling out

Some months after the rebels win a world, the leader may quarrel with a rival. You have a few months to hear about it. You can back one of them, with the odds shown, or back them heavily for better odds. If that side comes out ahead you get your money back and about a third more. You can also pay to have them share power. A quarrel can end in fighting in the streets.

### War Record

**War Record** in Intel lists the wars that have been fought, who fought them and how each one ended.

### World traits

A world can have one trait, shown as a condition on the colony screen. Point at it to read what it does.

| Trait | Which worlds | What it does |
|---|---|---|
| Occupied world | Held by somebody who conquered it | Loyalty falls a little faster in peacetime. It ends when the world is freed. |
| Devout world | Mostly Luddic | Loyalty falls more slowly. Damage recedes a little faster after a war. |
| Crowded world | Size 6 or more | Loyalty falls a little faster. War Damage builds up faster. |
| Factory world | Heavy industry | Loyalty falls a little faster. In a war the rebels slowly gain Control. |
| Garrison world | Military base or high command | Loyalty falls more slowly. In a war the government slowly gains Control. |
| Harsh world | High hazard | War Damage builds up faster and recedes more slowly. |
| Farming world | Farming or aquaculture | Loyalty falls more slowly. Damage recedes faster after a war. |
| Mining world | Mining | In a war the rebels slowly gain Control. Damage builds up more slowly. |

### Outposts

Talk to the port at one of your Nexerelin outposts and choose **Use the outpost for something else**.

**Supply a cell.** Leave supplies, small arms or heavy armaments in the outpost's storage. Each month some of it goes to your cell on a world within 10 light-years, or to the rebels there in a war. A large load sent into a war helps the rebels gain Control. The runners charge 5,000 credits for that, and each war can only be helped this way once a month.

**Rent berths.** Pirates pay 4,000 credits a month and their ships come to the system. They leave you alone. You can rent at two outposts at most, and only one in each system.

Either arrangement gets noticed in time and a patrol comes to look. If it gets through you are fined, you lose standing, and the outpost is shut for six months. Each time costs more. You can fight the patrol off.

### Your own colonies

A colony of yours of size 3 or more can rise against you if it has low stability or shortages for a long time. Intel warns you long before it comes to war. You can make concessions, talk, station marines there or use force. A colony that is left alone through all the warnings breaks away and is at war with you.

### When somebody else invades

Loyalty decides whose side the people take. At 68% Loyalty or less some of them come out to help the invader land, more of them the lower it is. Above 35% they turn on an invader who holds at least half the world's sites once the battle has lasted as many days as the world's size, and again after as long, three times at most. A former ruler coming back is not treated as an occupier.

### Your own carriers

Join any ground battle with carriers in your fleet and two more abilities appear: a strafing run for fighters and a bombing run for bombers. A full run needs as many wings as the world's size. The carriers lose 5% combat readiness, and 3% more for every flight that is shot down. They need at least 20% to launch, and like all fleet support they have to wait until the station overhead is beaten. The Warthog counts as a bomber here.

### Aircraft

A network with a **Stronghold** flies in the final battle, in an uprising and underground. It has three runs, two days apart, shared between two orders on the abilities page:
- **Strafing Run.** Broadswords. Every enemy unit on the target loses about 20% morale and 8% of its troops. Units that lose their nerve rout.
- **Bombing Run.** Warthogs. Every enemy unit on the target loses about 25% of its troops and 5% morale.

A government that holds a working Patrol HQ, Military Base or High Command has three fighters of its own. They strafe once, from the third day, and go up to meet your runs whenever they are rested. Take the base and they stay on the ground.

**Anti-air fire.** Heavy Batteries cover the whole planet at full strength. Ground Defenses cover it too, but are weaker away from their own site. Either is half as dangerous while troops are fighting at the guns. Heavy units on the target add to the risk. The run's dialog shows the odds for every target before you commit, and every aircraft lost weakens the runs that follow.

If a network runs itself, its field commanders decide when to fly.

Only a winning attacker ends the war. An uprising that wins brings **Reform** or **Independence**. A government that wins underground gets a **Government victory**, and every facility loses a level. If the defender holds, the war goes on: Control moves 20 points toward the side that held, the attacker is left with its losses, and the next battle comes at least six months later. A network that holds twice in a row usually has the Control to rise. Month 18 ends any war on the terms below.

### Nations, and governments that lost everything

A world that wins **Independence** becomes its own faction, with its own name and flag, run by Nexerelin like any other power. If it beat its old ruler in battle, that government is worn out. For 18 months it will not declare war on the nation or attack it, and the two stay on bad terms. An attack by the nation ends the truce early. Afterwards the old ruler is free to come back for the world. Intel shows the end date and warns you a month before. Your own government is never held to a truce. If the ruler let go when the war ran out of time, they are only on bad terms and there is no truce. If your movement led the uprising, the nation takes your movement's name and flag; it is not yours to command. Any other nation picks one of the base game's player flags at random, and one of forty names, eight for each kind of nation; none is used twice until all forty have been. No two nations share one, none takes the flag your faction flies, and the game's flag picker does not offer you one that a nation is using. Up to half the fighters who survive the war join the new garrison. A nation remembers who used to rule it and looks for friends who fear the same power. Pirates, the Luddic Path and the Remnant are its enemies from the start, as they are everyone's. If it is conquered, its movement goes underground, and a later victory brings the same nation back. Up to twelve nations can exist at once; after that, freed worlds join the Independents.

**Beneath Notice.** Major powers leave a newborn nation alone unless it was theirs or it provokes them. A power's strategy page says why, with the nation's name first: "... has a new flag and not much else. It is not worth a fleet." Attacking a power, taking one of its worlds or allying with its enemy gets its attention. Pirates and other outlaws are not held back, and neither are you.

**Frontier Rush.** A newborn nation's worlds carry this condition. "A new and untamed world, free from the usual oppression of the Sector. Settlers, prospectors and people with nothing to go back to are arriving by the shipload. Life here is survival, self-reliance and only the necessities, and they keep coming anyway." Faster population growth. Increased demand for weapons and supplies, reduced demand for luxury goods. It ends once the nation holds three worlds, or ten years after it was founded.

How a world won its freedom decides what kind of state it becomes. Its page in the faction list tells the story.

- **Avenger**, out of a ruinous war. Militarist and hard to tire. It arms first and wants its old ruler to pay.
- **Liberator**, out of a network that raided and stole. It runs agents, stirs up rebellions and pays for uprisings against its old ruler.
- **Federalist**, out of a short war with most people behind it. It makes friends, joins alliances and settles new worlds.
- **Merchant**, a rich trading world. It builds, trades, sends colony expeditions and avoids wars.
- **Recluse**, a small or battered world. It fortifies, starts no wars and founds no colonies.

Two free nations that become friendly start an alliance of their own, and others join as they grow friendly with it. Nations that broke from the same ruler start out on good terms. Once three nations belong, the Independents can join too. They sit out the alliance's wars unless they are attacked themselves, and they leave if another alliance absorbs it. It works like any other Nexerelin alliance, and your own faction can join through Nexerelin's usual offers.

A faction that loses its last world can still come back. Loyalists on its former worlds can fight to restore it, with less money than a living backer would send. After ten years without progress the cause fades.

### How it ends

A decisive war produces one of five political settlements. Nexerelin's own rebellion and conquest results do not apply, and a victory never hands the world to you or your faction.

1. **Government victory.** Triggers when the government wins the assault underground, the uprising collapses (fewer than 2 equipped fighters and cannot negotiate), Control hits 0% (without ground wars), or month 18 ends below 40% Control, whatever the Damage. Throwing back an uprising does not end the war, unless `finalBattle` is off. Like every settlement, it drains most rebel backing (Loyalty rises sharply); it also ends your cell after defeat, purges underground networks, and starts a 36-month recovery.
2. **Reform.** Triggers at month 18 with Control at 40% or more, unless the terms are Independence; on a rebel victory below 75% Damage with a Reform platform (or Reform player aim when your cell leads); when a never-fought Reform movement negotiates at 50%+ Control with fewer than 2 equipped fighters; or when a blocked Independence or guarded-Fragmentation transfer falls back to Reform. The existing owner stays, recovery counters 1 unrest point, and networks that did not win stand down half their reserve and halve exposure.
3. **Independence.** Triggers on a rebel victory below 100% Damage with an Independence (or unorganized) platform or player Independence aim, at month 18 with Control at 60% or more and that aim, or on **any rebel victory at 75–99% Damage** (even for a Reform movement or Reform player aim). The world becomes a new nation, or joins the **Independents** if twelve nations already exist or `nations` is off (or falls back to **Reform** if Nexerelin cannot transfer it). At 75–99% Damage, it adds 3 recent unrest points and leaves heavy damage to recover over 36 months.
4. **Restoration / Reunification.** On an NPC-led Independence victory (including at 75–99% Damage), if the world's former owner is hostile to the current holder, backed and recognized the rebels (at 70%+ Control), and still holds an eligible nearby base within 15 light-years, the world returns to that former owner instead of becoming a nation. Uprisings led by your cell, by a Reform movement or by an unorganized movement never return it; fighting under the former flag alone does not guarantee reunification.
5. **Fragmentation / Collapse (100% Damage).** Only **100% Damage** triggers Fragmentation or Collapse (75–99% Damage is Independence with heavy damage, not Fragmentation). With ground wars enabled, a rebel battle victory that still leaves Damage at 100% after the battle triggers it (as does 100% Damage with ground wars off), while a government win underground still yields **Government victory** and month 18 still uses Control terms:
   - **Unguarded worlds** decivilize into a ruin and lose their political record. Any cell there closes: **fighters and heavy weapons are lost**, while **remaining credits and supplies transfer first to non-frozen sister cells of the same movement (as storage allows), and for your cell any leftover credits and supplies return to your fleet**.
   - **Guarded worlds** (faction and regional capitals, story-critical worlds, reserved worlds and systems, player colonies, and hidden or discoverable worlds) never decivilize. Eligible targets such as capitals break away to the Independents as **Fragmentation** (or fall back to **Reform** if Nexerelin cannot transfer them); protected story or reserved worlds keep their current owner.

**Winners stand down.** A movement that gets what it fought for goes home at the end of the month: independence, a return to its former ruler, a government beaten in battle, or the charter a Reform movement asked for. Its fighters leave without losses, its network closes, and its credits and supplies go to sister networks. If your cell led the war, it stands down too: the monthly cost ends and the fund, stores and facilities stay. You can found a new cell there once the world has recovered. A movement that settled for less than it wanted keeps its network, with half its fighters.

If the war ends another way — for example, the world changes hands — the fighting stops without a separate settlement and the fighters return to the reserve.

During civil war, local demand for supplies, food, marines, heavy armaments and fuel rises by one economy level, or two at 50% Damage. This can raise prices through shortages. Demand returns to normal when the war ends. In a ground battle, a contested or captured objective can disrupt its industry for five days. Existing disruption is left alone.

**Sabotage.** Raids replace sabotage. With `raids` off, in each month of a civil war that is not being fought in the open, the leading network may send a team against one of the world's industries (never the spaceport, and never one that is still shut down). It needs at least 20 armed fighters. Its fighters and their training are weighed against the garrison: a team only faces the guards at one site, so a network half as strong as the garrison usually succeeds, and one a quarter as strong usually fails. Success shuts the industry down for 30 to 120 days, which moves Control toward the rebels by one point a month while it lasts. Loyalty does not change during a war. Every attempt costs some fighters, and a failed one costs more.
