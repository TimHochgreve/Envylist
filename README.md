<p align="center">
  <img src="docs/icon.png" width="112" alt="Envylist icon">
</p>

<h1 align="center">Envylist</h1>

<p align="center">
  <b>The to-do list where unfinished tasks get jealous.</b><br>
  For Android · fully offline · built for the home-screen widget
</p>

<p align="center">
  <a href="https://timhochgreve.com/websites/Software/"><b>⬇ Download (APK)</b></a> ·
  <a href="#installation">Installation</a> ·
  <a href="#license">License</a>
</p>

<p align="center">
  <img src="docs/screenshots/widget.png" width="250" alt="Widget on the home screen">
  &nbsp;
  <img src="docs/screenshots/app.png" width="250" alt="The list in the app">
  &nbsp;
  <img src="docs/screenshots/objection.png" width="250" alt="A task raising an objection">
</p>

---

## What is it?

Every to-do app can tick things off. Envylist gives your tasks **feelings**:
every time you close a finished task, all other open tasks of the same list get a little more jealous –
and they let you know.

| Envy | Level | The task says, for example … |
|:---:|---|---|
| 👀 | slightly jealous | "Hello? I'm still here." |
| 😒 | annoyed | "Oh, so that one is more important. Interesting." |
| 😤 | really jealous | "I want to speak to the manager!" |
| 🤬 | objection | "I officially protest against 'Clean the windows'!" |

Every task has its own temper: each one rolls its own path through the levels,
so tasks added together don't all start complaining at the same moment.
Jealous tasks now and then sneak one place up the list – the more jealous, the more often.
On the objection level a task sometimes speaks up **before** you tick off another one –
and a task that gets ignored long enough eventually pushes itself to the top.
So the unpleasant chores can't hide at the bottom forever.

## Levels & treats

Envylist also has a carrot, not just a stick. Every closed task earns XP – the more jealous it was,
the more it is worth. How much exactly stays a little secret: the bar just fills up. When it is full you reach
a new level, with confetti, and a **treat** pops up somewhere in your list: a green task just for you,
like *Go get yourself an ice cream*, *Order something tasty tonight* or *You're done for today!*

Treats are never jealous and never complain. Tap it when you enjoyed it and confirm with the checkbox (so none goes by accident) – it even calms the others down a little.
Add your own favourite treats and switch off any of the 4 built-in suggestions you don't like.

### Daily quest

Every morning each list picks one of its open tasks at random as the **daily quest**: it gets a glowing frame
and brings double XP. A task that was the quest won't be picked again for three days (unless the list is
nearly empty). In the app you can reroll the quest with the round arrow at the top – you start with one reroll and get a new one
three days after using it. If the quest has subtasks, every one of them brings double XP too.

## Subtasks

Big tasks can be split up: open a task's menu (⋮) and add subtasks – right away or later. They sit slightly
indented under their task, and the task and its subtasks are one group:

- **One envy for the whole group.** Subtasks are never jealous themselves; the group keeps growing jealous
  as a whole, even when you add subtasks later.
- **Every closed subtask brings the XP of the whole task** – a big, neglected task pays off piece by piece.
- **Working on it calms it down:** each closed subtask takes 2 envy points off its own group, while the other
  tasks of the list get jealous as usual.
- Closed subtasks stay ticked off under their task. The **main task is ticked off last**, once all subtasks are
  done; then the whole group moves to the archive together.

## Features

- **Widget first:** everything works right on the home screen – tick off, add, reorder, close.
  To move a task in the widget, pick "Move" in its menu and tap the spot where it should go.
  The widget can be stretched to almost full screen.
- **One tap and it's done** (struck through); ↺ resets. Closing it with the checkbox confirms it – treats too.
- **Close instead of delete:** finished tasks are ticked off, glow for a moment and move to the archive –
  a nice list of everything you got done. Ticked by accident? Just tap again.
- **Multiple lists**, multi-line tasks, **subtasks**, drag & drop sorting.
- **More than 90 voice lines** in English and German, depending on the task's mood.
- **Tap to learn:** every envy badge and every symbol explains itself on tap.
- Adjustable envy speed (one setting), light and dark mode, Android themed icon.

## Privacy

Envylist has **no internet permission**. No account, no ads, no tracking and no Google services.
Your tasks stay on your phone only. Works on GrapheneOS and other Android systems without Google.

## Installation

Envylist is not on the Play Store (yet); it comes as an APK file:

1. On your phone, open **[timhochgreve.com/websites/Software](https://timhochgreve.com/websites/Software/)**
   and download **Envylist**.
2. Tap the downloaded file.
3. The first time, Android asks whether your browser or file manager may install apps –
   choose **Allow**, go back, then tap **Install**.
4. Long-press the home screen → **Widgets** → drag **Envylist** onto the home screen.

**Updates:** download and install the new version the same way – your tasks are kept.

Requires Android 8.0 or newer.

## Quick guide

| Symbol | Meaning |
|:---:|---|
| ○ | open – tap when done |
| ✓ | done |
| ↺ | reset (or long-press the task) |
| ☐ | close: moves to the archive |
| ⋮ | task menu: move, edit, add subtasks, delete |
| ↳ 2/5 | subtasks done out of all – the main task is ticked off last |
| 👀 😒 😤 🤬 | envy levels – tap for details |
| 🌿 | treat – tap when you enjoyed it, then confirm with the checkbox |
| 2× XP | daily quest – double XP today; the round arrow at the top of the app rerolls it |
| ③ ▰▰▱ | your level – the bar fills as you close tasks |

---

## For developers

Native Android app in **Kotlin** with **Jetpack Compose** (app), **Glance** (widget),
**Room** (database), **DataStore** and **WorkManager**.

```sh
./gradlew :app:testDebugUnitTest   # tests of the envy rules
./gradlew :app:assembleDebug       # test build "Envylist Debug" (installs next to the real app)
./gradlew :app:assembleRelease     # signed release APK (needs keystore.properties)
```

Requirements: JDK 17+ and the Android SDK (`local.properties` → `sdk.dir`).
For signed release builds, put a `keystore.properties` into the project folder
(it is never committed):

```properties
storeFile=C:/path/to/keystore.jks
storePassword=...
keyAlias=...
keyPassword=...
```

| Folder | Content |
|---|---|
| `app/src/main/java/app/envylist/domain` | Pure game rules: envy, levels, objections, pushing to the top, ordering |
| `app/src/main/java/app/envylist/data` | Room database, `TaskRepository` (every change refreshes the widgets), settings |
| `app/src/main/java/app/envylist/widget` | Glance widget, actions, small dialog windows (input, menu, objection, info) |
| `app/src/main/java/app/envylist/ui` | Compose app: lists, archive, settings |
| `app/src/main/res/values*/voice.xml` | All voice lines of the tasks |
| `tools/icon` | Scripts that generate the app icon |

Envy is not stored but derived: a task's envy is the number of completions of *other* tasks
in its list since it was started. A completion only counts once the finished task is closed
(moved to the archive), so an accidental tick costs nothing as long as you take it back before closing.
The settings hold one average step per level: every task rolls each step anew within ±50 %
(a step of 10 becomes 5–15 on top of the previous level), seeded from the task, so it stays stable.

## License

© 2026 Tim Hochgreve – **all rights reserved.**
The source code is published for viewing; Envylist is **not open-source software**.
You may use the app privately; redistribution, publishing modified versions, commercial use,
and use of the name or icon require written permission.
Details: [LICENSE](LICENSE). Open-source libraries used: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
