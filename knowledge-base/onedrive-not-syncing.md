---
id: onedrive-not-syncing
title: OneDrive is not syncing
category: SOFTWARE
keywords: OneDrive, not syncing, sync pending, sync error, files not updating, red cross OneDrive, processing changes
---

## Symptoms

Files in OneDrive show a red cross or a sync icon that never finishes, or changes made on one device do not appear on another.

Usual priority: MEDIUM. HIGH if the user cannot open files they need today.

## First-line steps (L1)

1. Select the OneDrive cloud icon in the taskbar. If it shows an error, read it: it usually names the file that is causing the problem.
2. Check the user is signed in to OneDrive with their work account.
3. In the OneDrive menu, choose Pause syncing, wait a minute, then Resume syncing.
4. Look for a file with a very long name or with characters OneDrive does not allow, such as `"`, `*`, `:`, `<`, `>`, `?`, `/`, `\` or `|`. Rename it.
5. Check there is free space on the computer and in OneDrive.
6. Restart the computer.
7. The files are still available in a browser at https://www.microsoft365.com while this is fixed.

## Admin steps (L2)

1. Check the user's licence includes OneDrive and that their storage is not full.
2. Unlink and relink the account: OneDrive Settings > Account > Unlink this PC, then sign in again.

## Escalate when

- Files are missing rather than slow to sync. Check the OneDrive recycle bin first, then escalate.
