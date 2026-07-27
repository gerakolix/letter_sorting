# Distribution & updates

How Briefsortierung gets onto the social workers' phones and how bug fixes reach them — without
the Play Store, and without giving the app internet access.

## How it works in one picture

```
you: git tag v1.2.3  ──►  GitHub Actions builds + signs the APK  ──►  GitHub Release
                                                                            │
social worker's phone:  Obtainium  ◄── watches the releases ── notices ─────┘
                            │
                            └─►  "Update available"  ──►  one tap  ──►  installed
```

The letter app itself has **no `INTERNET` permission** and never talks to the network. A separate
app, **Obtainium**, does the checking and downloading, so the privacy guarantee stays intact:
names and room numbers still physically cannot leave the device.

Updates work only because every release is signed with the **same key**. Android refuses to
install an update signed by a different key. So the signing key is the crown jewel — set it up
once, back it up, and never lose it (see the warning at the bottom).

---

## First-time GitHub setup (the git part)

Do this once to get the project onto GitHub. It assumes `git` is installed; the `gh` commands are
optional shortcuts (install GitHub CLI from <https://cli.github.com>, or use the website where
noted).

### 1. Sign in

```bash
gh auth login        # follow the prompts: GitHub.com → HTTPS → login with a browser
```

No `gh`? Just make sure you have a GitHub account and are logged in on github.com.

### 2. Create the repository on GitHub

With the CLI, from inside the project folder:

```bash
cd path/to/letter_sorting
gh repo create letter_sorting --public --source=. --remote=origin --description "Mail-sorting app for a refugee housing complex"
```

Prefer the website? Go to <https://github.com/new>, name it `letter_sorting`, choose **Public**
(or Private), and **do not** let it add a README/.gitignore/license — this repo already has them.
Then connect your local copy to it:

```bash
git remote add origin https://github.com/<YOUR_GH_USER>/letter_sorting.git
```

### 3. Use `main` as the default branch and push

This project was initialised on `master`; GitHub's convention is `main`. Rename once and push:

```bash
git branch -M main
git push -u origin main
```

That uploads all the code and history. From now on, `git push` alone publishes new commits.

### 4. Add the signing secrets

Follow **Create the signing key** and **Add the four GitHub secrets** below. Without those four
secrets the release workflow will fail at the signing step.

### 5. Cut the first release

```bash
git tag v1.0.0
git push origin v1.0.0
```

Watch it build under the repo's **Actions** tab. When it finishes, the signed APK is on the
**Releases** page — that's the URL the social workers' Obtainium points at.

### Everyday git, from here on

See the **Development workflow** below — you test on the `dev` branch first, then promote to
`main` and release.

---

## Development workflow (dev branch + test phone)

Two branches, two channels:

| Branch | Builds | Where it lands | Who sees it |
|---|---|---|---|
| `dev`  | **Dev build** workflow → rolling *prerelease* | app **Briefsortierung DEV** (`…app.dev`) | your test phone |
| `main` | **Release APK** workflow → normal release (on a `v*` tag) | app **Briefsortierung** | the social workers |

The dev app has a different application ID and its own label, so it installs **alongside** the
real app on your test phone — you can have both, and testing never disturbs a production install.
Both are signed with the same key, so both update in place.

### One-time: set up the dev app on your test phone

You already have (or will add) the **stable** app in Obtainium as described in *Onboarding a
phone*. Add the dev app as a **second** Obtainium entry:

1. Obtainium → **Add App** → URL `https://github.com/gerakolix/letter_sorting`.
2. Before adding, open the app's settings in Obtainium and turn on:
   - **Include prereleases** — so it picks up dev builds.
   - **Filter APKs by regular expression**: `dev` — so this entry only ever grabs the DEV APK,
     never a stable release.
3. **Add**, then **Install**. It appears as **Briefsortierung DEV**, separate from the real app.

(The stable entry needs no prerelease toggle; to be safe you can give it the APK filter
`v[0-9]` so it only ever picks stable releases.)

### Day to day

```bash
# once, to create the dev branch (see below); afterwards just:
git switch dev
# ...make changes...
git add -A
git commit -m "Try: …"
git push
```

Every push to `dev` builds a signed DEV APK and publishes it as the rolling prerelease. On the
test phone, open Obtainium, pull to refresh, and tap **Update** on *Briefsortierung DEV*. Only
the newest dev build is kept; older ones are pruned automatically.

### Promote to production and release

When a change has tested well on the phone:

```bash
git switch main
git merge --ff-only dev      # bring the tested commits onto main
git push
git tag v1.2.3               # pick the next version
git push origin v1.2.3       # → Release APK workflow → the social workers' update
```

If `--ff-only` refuses (main moved on independently), use `git merge dev` instead and resolve as
usual. The version number is yours to choose; keep each part below 100 (see *Cutting a release*).

### Creating the dev branch (once)

```bash
git switch -c dev
git push -u origin dev
```

That first push already produces a dev build you can install to check the pipeline end to end.

---

## One-time setup (you, once)

### 1. Create the signing key

Run this once and keep the resulting `.jks` file safe. Choose strong passwords and **write them
down somewhere durable** (a password manager).

```bash
keytool -genkeypair -v \
  -keystore briefsortierung-release.jks \
  -alias briefsortierung \
  -keyalg RSA -keysize 2048 -validity 10000
```

It asks for a keystore password, your name/org (any sensible values), and a key password (press
Enter to reuse the keystore password — simplest).

**Back this file up now**, in at least two places you control (encrypted drive, password
manager vault). If it is lost, you can never again ship an update that installs over an existing
copy — every phone would have to uninstall (losing its resident list and any in-progress stack)
and reinstall.

### 2. Add the four GitHub secrets

The CI workflow reads the key from repository secrets. First turn the keystore into base64 text:

```bash
base64 -i briefsortierung-release.jks | pbcopy    # macOS: now on your clipboard
# Linux: base64 -w0 briefsortierung-release.jks
```

Then add the secrets. Either in the web UI (**Settings → Secrets and variables → Actions → New
repository secret**) or with the `gh` CLI:

```bash
gh secret set KEYSTORE_BASE64      # paste the base64 blob, then Ctrl-D
gh secret set KEYSTORE_PASSWORD    # the keystore password from step 1
gh secret set KEY_ALIAS            # briefsortierung
gh secret set KEY_PASSWORD         # the key password (same as keystore password if you reused it)
```

### 3. Public or private repo?

- **Public repo (recommended, simplest):** the source carries no personal data — no resident
  list, no letters — so there is little reason to hide it, and Obtainium needs zero configuration
  to read public releases.
- **Private repo:** also fine, but each phone's Obtainium then needs a GitHub personal-access
  token added in its settings. More steps per device.

---

## Cutting a release (you, per bug fix)

Pick the next version number (`MAJOR.MINOR.PATCH`, e.g. bump the last part for a bug fix), then:

```bash
git tag v1.2.3
git push origin v1.2.3
```

That's it. GitHub Actions builds, signs, and publishes the release; within a few minutes the APK
is attached to it. (You can also trigger it from the **Actions** tab → *Release APK* → *Run
workflow* and type the version — handy from a browser with no terminal.)

Keep each part of the version **below 100** (…, 1.0.99, 1.1.0, …). The `versionCode` Android uses
to tell "newer" is computed as `MAJOR*10000 + MINOR*100 + PATCH`, so it only stays monotonic if
each part stays under 100.

Within ~a day (or immediately if they open Obtainium and pull to refresh) every phone shows the
update.

---

## Onboarding a phone (each social worker, once)

Give them this one-pager. It takes about five minutes per phone.

1. **Install Obtainium.** Open the phone's browser and go to
   `https://github.com/ImranR98/Obtainium/releases/latest`. Download the file ending in
   `.apk` and open it. Android will ask to *allow installing unknown apps* — say yes (this is a
   one-time permission for the browser).
2. **Add the letter app.** Open Obtainium → **Add App**. Paste the release page URL:
   `https://github.com/<YOUR_GH_USER>/letter_sorting` → **Add**. Obtainium finds the latest APK.
3. **Install it.** Tap **Install**. Grant the *install unknown apps* permission to Obtainium if
   asked. Done — "Briefsortierung" is now on the home screen.
4. **From now on**, when a fix ships, Obtainium shows an update. They tap **Update**, then
   **Install**. Their loaded resident list and settings are preserved across updates.

> If a phone was used during testing and already has a **debug** build installed, uninstall that
> first. The test build was signed with a different (debug) key, so the release build will refuse
> to install over it. This only bites once, at the very first release install.

---

## Building a signed release on your own machine (optional)

You normally never need this — CI does it. But to produce a signed APK locally (e.g. to sideload
onto one phone directly):

1. `cp keystore.properties.example keystore.properties` and fill in your real values (this file
   is gitignored).
2. Put `briefsortierung-release.jks` where `storeFile` points (repo root by default).
3. `./gradlew assembleRelease -PversionName=1.2.3 -PversionCode=10203`
4. The signed APK is at `app/build/outputs/apk/release/app-release.apk`.

---

## The one rule that matters

**Never lose the keystore, and never let it leak.** Back it up in two safe places today. It is
the single thing that cannot be regenerated — the code, the CI, the secrets can all be rebuilt,
but a new key means a forced uninstall/reinstall on every phone.
