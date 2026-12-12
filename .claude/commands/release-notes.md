---
description: Write Clipward "What's New" notes, put them in a release tag's message and push the tag to start the release
argument-hint: "[tag, e.g. r1.0.3+6 — defaults to the newest r* tag with its build number + 1]"
allowed-tools: Bash(git:*), Bash(gh:*), Write
---

Write release notes for a Clipward release tag and store them as that annotated tag's message.
Pushing an `r*` tag starts `.github/workflows/release.yml`, which reads the tag message and uses it as
the GitHub release body and as TestFlight's "What to Test" (iOS and macOS). So the notes must be in the
tag **before** it is pushed.

These are per-build notes. For the store "What's New" of a whole version (App Store and Google Play),
use `/version-notes`, and pass its `app-store.txt` here as the tag message for the store build.

1. Run `git fetch origin --tags --force` and `git fetch origin main`.
2. Work out the tag:
   - The newest existing tag is the first line of `git tag --list 'r*' --sort=-v:refname`.
   - The new tag is `$ARGUMENTS`. If that is empty, propose the newest tag with its build number + 1
     (`r1.0.2+5` → `r1.0.2+6`; a tag without `+N` → ask which version and build to use) and confirm it.
   - It must match `rX.Y.Z` or `rX.Y.Z+N`. The build number must be higher than any build already
     uploaded for that version, or App Store Connect rejects the upload.
   - The previous tag is the newest existing tag that is not the new one.
   - If the new tag already exists, go to step 8 instead.
3. The release is cut from `origin/main`. Show `git log -1 --format='%h %s' origin/main` so the user
   knows which commit they are releasing.
4. Read what changed between the previous tag and `origin/main`:
   `git log --no-merges --format='%h %ad %s%n%b' --date=short <previous>..origin/main`, then
   `git show --stat --format= <sha> -- desktop-clipit ios-clipit android-clipit` for each commit, and
   read diffs where a subject is unclear.
5. Write user-facing "What's New in Clipward" notes in App Store style:
   - Group them under short headings (a new feature, improvements, fixes), with plain `•` bullets.
     Say which platforms a change is for when it is not all of them (for example "On iPhone, …").
   - Describe what the user can now do, not how it was built. Leave out class names, tests, refactors,
     CI, signing, build numbers, chores and website or marketing work.
   - Analytics or crash reporting changes get one plain line about privacy, not implementation detail.
   - Plain text only, no Markdown, no lines starting with `#`, and under 4000 characters (the App Store
     and TestFlight limit).
6. Show the draft to the user and wait for their approval or edits. Do not create or push anything
   before they say yes.
7. Once approved, write the notes to a file in your scratchpad directory, then run:
   `git tag -a --cleanup=verbatim <tag> origin/main -F <file>` and
   `git push origin refs/tags/<tag>`.
   The push starts the release workflow. Confirm with `git tag -n99 -l <tag>`, link the run with
   `gh run list --workflow release.yml --limit 1`, and give the user the final text to paste into
   App Store Connect ("What's New") and Google Play, which the workflow does not fill in.
8. If the tag already exists (its build already ran), do not move or re-push it: that re-runs the whole
   release and the App Store uploads fail on the duplicate build number. Instead, after the user
   approves the notes, update only the GitHub release text with
   `gh release edit <tag> --notes-file <file>`, and tell the user that TestFlight's "What to Test" for
   that build has to be edited in App Store Connect by hand. Suggest a new `+N` tag if they want a fresh
   build with the notes everywhere.
