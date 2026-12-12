---
description: Write store-ready "What's New" notes for a whole Clipward version (all its rX.Y.Z+N builds) for App Store Connect and Google Play
argument-hint: "[version, e.g. 1.0.3 — defaults to the version of the newest r* tag]"
allowed-tools: Bash(git:*), Bash(gh:*), Bash(wc:*), Write
---

`/release-notes` writes notes for one build (one tag): what changed since the previous build. The
stores, though, show one "What's New" per **version**, to people coming from the last version they
installed. This command writes those version-wide notes once per version, in
`release-notes/<version>/`:

- `app-store.txt`: App Store Connect "What's New" for iOS and macOS. Plain text, under 4000 characters.
- `google-play.txt`: Google Play Console "What's new in this release". Plain text, **at most 500
  characters** (Play's limit per language).

1. Run `git fetch origin --tags --force` and `git fetch origin main`.
2. Work out the version: `$ARGUMENTS`, or if empty the `X.Y.Z` of the first line of
   `git tag --list 'r*' --sort=-v:refname`. Confirm it with the user.
3. Find the range:
   - This version's tags: `git tag --list "rX.Y.Z" "rX.Y.Z+*" --sort=v:refname`.
   - The base is the newest tag of the **previous** version (the newest `r*` tag that sorts below
     `rX.Y.Z`), so the notes cover everything since the last version users could have installed.
   - The end is the newest tag of this version, or `origin/main` if the user is about to cut a new
     build of it (say which you used).
4. Read what changed:
   - Each tag's message in the range: `git tag -l --format='=== %(refname:short)%n%(contents)' <tag>`.
     Messages starting "What's New in Clipward" are already user-facing; the rest are developer notes.
   - `git log --no-merges --format='%h %ad %s%n%b' --date=short <base>..<end>`, and
     `git show --stat` or the diff where a subject is unclear, so nothing user-facing is missed.
5. Merge it into one set of notes for the version, in the voice of `/release-notes` step 5:
   - Describe the version as a whole. A feature added in one build and polished in a later one is
     one bullet. Drop anything a later build reverted or replaced.
   - Leave out CI, signing, store validation fixes, SDK or target-API bumps, build numbers and other
     changes users cannot see.
   - `app-store.txt`: headings and `•` bullets, platform named where a change is not everywhere
     ("On iPhone, …", "On Mac, …"). Under 4000 characters.
   - `google-play.txt`: Android only. Drop iPhone, Mac, Windows and Linux items; keep the ones that
     apply to every platform. One short heading line, then short `•` bullets. Check
     `wc -m release-notes/<version>/google-play.txt` is **500 or less** and trim until it is.
6. Show both texts and their character counts to the user and wait for their approval or edits.
7. Once approved, write the files. Do not commit, push or tag without the user's go-ahead. Then:
   - If the version's store build is not tagged yet, offer to run `/release-notes` for it with
     `app-store.txt` as the tag message, so the GitHub release body and TestFlight's "What to Test"
     carry the version-wide notes too.
   - If it is already tagged, offer `gh release edit <tag> --notes-file release-notes/<version>/app-store.txt`.
   - Remind the user where to paste each file: App Store Connect → the app → the version → "What's
     New in This Version" (iOS and macOS each), and Play Console → Test and release → the track's
     release → "Release notes" (between `<en-US>` and `</en-US>`).
