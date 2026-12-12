# Aura Software / App Creation Studio (AURA 8.0)

Aura can help you go from an **idea** to **prototype files** on your phone.
It cannot compile or build a real app on the phone. Every generated project
says so, clearly:

> **Prototype files ready — building needs a computer/GitHub**

## The workflow

1. **Idea** — you describe what you want (title, description, features).
   Stored as a `CreationIdea8` in the encrypted `aura_universe8_data` store.
2. **Technical spec** — Aura drafts a spec: summary, feature list,
   screens/pages, data needs, constraints.
   - If an AI provider key is configured (Agent → Brain), the provider
     drafts the summary + features and the spec is labelled with the
     provider name.
   - If no provider is configured, or the provider does not answer, Aura
     uses built-in templates and labels the result
     *"Template-based generation (no AI provider was used for this text)"*.
     Template text is never dressed up as AI output.
3. **Architecture plan** — layers, components, data flow, and the concrete
   steps needed to build the real thing on a computer/GitHub.
4. **Prototype files** — generated into app-private local storage
   (`filesDir/universe/projects/<project-slug>/`):
   - `index.html` — open in any browser to try the prototype
   - `styles.css`, `app.js` — prototype styling and behaviour
   - `README.md` — what the folder is, with the prototype label
   - `docs/SPEC.md`, `docs/ARCHITECTURE.md` — spec and architecture
5. **Explore / view / edit** — the file explorer model (`ProjectFiles8`)
   shows a folder tree; text files can be viewed and edited. **Every save
   creates a new version**; earlier versions can be restored (restoring
   also creates a new version, so history is never destroyed).
6. **Export** — the project is zipped (`cacheDir/universe-exports/<slug>.zip`)
   and shared through the Android share sheet. The share text always
   includes the prototype label so whoever receives it is not misled.

## What "prototype" honestly means

- The HTML/CSS/JS is a **clickable mock-up** of the idea, not the finished
  product. Feature logic is placeholder behaviour.
- Nothing has been compiled, installed, tested on other devices, or
  published anywhere.
- No API keys are ever hardcoded into generated files.

## Building the real app — what you need

One of these routes:

### Route A: Web app (easiest)
1. Unzip the export on a computer.
2. Open `index.html` in a browser — the prototype runs as-is.
3. Grow it into a real web app with any editor, then host it anywhere
   (GitHub Pages, Netlify, your own server, …).

### Route B: Android app via GitHub Actions (no computer needed)
1. Create a GitHub repository and upload the project files.
2. Ask Aura to generate the Kotlin/Compose source for the app
   (Aura writes source files; it still cannot compile them on the phone).
3. Add a GitHub Actions workflow that builds the APK on GitHub's servers
   (this is how Aura's own APKs are built).
4. Download the built APK from the Actions run and install it.

### Route C: Android app on a computer
1. Install Android Studio on a computer.
2. Create a new project and port the prototype screens/logic, using
   `docs/SPEC.md` and `docs/ARCHITECTURE.md` as the blueprint.
3. Build, test on a real device, then share/publish.

## Where things live in code

| Piece | File |
|---|---|
| Idea/spec/architecture models, template generation, versioned file model, export manifest | `app/src/main/java/com/aura/aura_ui/universe/CreationStudio8.kt` |
| Local storage, zip export, share intent, AI-or-template generation | `app/src/main/java/com/aura/aura_ui/universe/CreationFiles8.kt` |
| Persistence of ideas (encrypted store) | `app/src/main/java/com/aura/aura_ui/universe/UniverseStore8.kt` |
| Unit tests | `app/src/test/java/com/aura/aura_ui/universe/Universe8Test.kt` |

## Safety notes

- Generated/edited file paths are sanitised: absolute paths and `..`
  traversal are rejected, so a project can never write outside its folder.
- Export zips go to `cacheDir`, which the existing FileProvider already
  covers — no extra permissions are requested.
- Deleting a project or sharing it outside the phone is a consequential
  action and always needs your explicit confirmation.
