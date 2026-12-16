# CAPRI // Feature & Personality Roadmap (`evdroid`)

A living brainstorm of playful, *Cyberpunk: Edgerunners 2*-inspired features, `lachydotmcg/capri-desktop` ports, and deep Android integrations that give CAPRI real character while staying fast and local on Snapdragon NPU (`SM8845`).

---

## 1. Safety & Control With Character

### Side-Docked "Tap Capri to Abort" (Kill-Switch Companion)
- **Problem:** When `ReactiveUiLoop` goes off-script mid-task, hiding the HUD completely leaves no quick way to stop it.
- **Idea:** While `AgentState.ExecutingPlan` is active, shrink the `TYPE_APPLICATION_OVERLAY` HUD into a tiny, non-blocking floating Capri sprite docked on the **right/top edge** (`dangle` or `peek` pose with a pulsing crimson aura).
- **Playful Behavior:**
  - Tapping her **immediately aborts** `agentLoop.cancel()`, triggers a `denied.wav` / glitch spark burst, and drops a snarky line (*"Whoa—brakes slammed. My bad, runner."*).
  - Double-tapping or long-pressing re-expands the full Relic HUD.

---

## 2. Direct Ports From `capri-desktop`

### 2.1 Micro-SFX Feedback (`assets/sfx/`)
Port `capri-desktop`'s crisp cybernetic sound cues (`mf-open.wav`, `mf-close.wav`, `ui-press.wav`, `ui-tab.wav`, `switch-on.wav`, `switch-off.wav`, `denied.wav`, `pop-above.wav`) via Android `SoundPool`:
- `mf-open` when Moto AI double-tap pops the HUD.
- `denied` when UPI/checkout guardrails block an auto-action or when you abort mid-step.
- `switch-on` / `switch-off` on **RIG** toggles.

### 2.2 Time-of-Day Greetings & Late-Night Check-Ins (`Brain.cs` / `Chimes.cs`)
Swap generic greetings for time-aware lines spoken on HUD open or hourly chimes:
- **05:00 – 11:59:** *"Good morning, runner."* / *"Coffee first, or are we breaking things?"*
- **12:00 – 21:59:** *"Miss me, runner?"* / *"What's the gig?"*
- **22:00 – 04:59:** *"Isn't it late, runner?"* / *"Your REM cycle is crying, go to sleep."*
- **Halloween (Oct 31):** *"Boo! Happy Halloween, runner."*

### 2.3 Mood, Sulk & "Bribe" System (`CapriCare.cs`)
- If you repeatedly cancel her mid-action, ignore her, or spam-poke her sprite, her mood shifts to **Sulking** (`capri_holocall_angry` portrait, dry one-word replies like *"Fine."* or *"Do it yourself."*).
- **Recovery:** Saying *"sorry"*, giving her a head-pat (gentle swipe gesture on the sprite), or tossing a virtual **"treat"** / sticker from the HUD restores her cheerful smirk.

### 2.4 Edge `Dangle`, `Peek`, & `Nap` Poses
- **`PEEK`:** When the HUD is minimized or listening passively, Capri peeks just her hair spikes and green visor over the card edge.
- **`NAP`:** After 20s of inactivity on **LINK**, she curls into `laydown` and naps until you tap or speak.
- **`DANGLE`:** When docked on the side during background tasks, her legs dangle off the edge of the floating pill.

### 2.5 "Her Computer" (`ENGRAM` Diary & Stickers)
- A playful secondary tab/drawer inside **ENGRAM** styled like Capri's own cluttered desktop:
  - A **Diary** where she summarizes what *she* thinks happened today based on your saved memories (*"Watched the runner open Reddit 14 times. Still no productivity."*).
  - Unlockable **Stickers** (`blossom`, `bomb`, `sparkles`, `mushroom`) you can pin onto cards.

---

## 3. Google, Calendar & Digital Wellbeing Integrations

### Current Status in `evdroid`
| Surface | Current Support | What's Needed |
|---|---|---|
| **Google Calendar** | `READ_CALENDAR` is in `AndroidManifest.xml` and `CalendarActions.kt` already reads synced local/Google events via `CalendarContract` and opens pre-filled `ACTION_INSERT` sheets. | Grant Calendar permission in Android; optionally add `WRITE_CALENDAR` for silent background event creation. |
| **Digital Wellbeing / Screen Time** | `PACKAGE_USAGE_STATS` is declared in `AndroidManifest.xml`, but no `UsageStatsManager` query helper is wired yet. | Add a `UsageStatsHelper` querying `UsageStatsManager.queryUsageStats(...)` + a **Usage Access** toggle in **RIG**. |
| **Gmail / Tasks / Drive** | Not wired via OAuth (currently relies on Accessibility / opening the app). | Optional Google Sign-In + REST scope, or keep it 100% local via NotificationListener + Accessibility. |

### Playful Ideas Built on UsageStats & Calendar
- **Doomscroll Bouncer (`Doomscroll.cs` on Android):**
  - Uses `UsageStatsManager` to track continuous minutes in Instagram, Reddit, YouTube Shorts, or X.
  - After a configurable limit (e.g., 15 mins), Capri pops her `CapriOverlayService` head onto the side of the screen: *"17 minutes of reels, runner. Your thumb's gonna fall off—want me to lock it or are we pretending this is research?"*
- **Calendar Nagging With Personality:**
  - Before a meeting in `CalendarContract`, Capri reads the event and delivers a cheeky heads-up (*"You've got 'Sync' in 10 minutes. Look alive."*).
- **Screen-Time Roast Card:**
  - Ask *"roast my screen time"* -> Capri pulls today's top 3 apps from `UsageStatsManager` and gives a 2-sentence verdict.

---

## 4. More Playful Android-Native Ideas

1. **Battery & Thermal Drama:**
   - When battery drops below 15% or SoC thermal throttling kicks in during GenieX NPU inference, Capri switches to dramatic low-power banter (*"12% juice left—plug me in before I flatline, runner."*).
2. **Notification Snitch (Holocall Whisper):**
   - Using `NotificationListenerService`, when a VIP contact texts while your phone is on your desk or headphones are in, Capri whispers a 1-line summary in `af_sky` (*"Psst—Mom just texted. Looks urgent."*).
3. **Sarcastic Alarm / Timer Companion:**
   - When setting a 6:00 AM alarm, she adds dry commentary (*"6 AM? Bold of you to assume we're waking up on the first ring."*).
4. **Screen-Scan "Roast This" Chip:**
   - Alongside `[SCAN SCREEN]` and `[REMEMBER]`, add a playful `[ROAST]` chip on the HUD that reads the current app/post/meme via `OpenDroidAccessibilityService` and drops a witty 1-sentence Capri hot take.
5. **Charging / Plug-In Reaction:**
   - Listening for `ACTION_POWER_CONNECTED` when the screen is on -> tiny floating spark animation + *"Mmm, fresh voltage."*
