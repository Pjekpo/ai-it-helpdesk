---
id: outlook-password-prompts
title: Outlook keeps asking for a password
category: EMAIL
keywords: Outlook, password prompt, keeps asking for password, need password, credentials, sign in again, disconnected
---

## Symptoms

Outlook on Windows repeatedly shows a sign-in or password box, or shows "Need Password" or "Disconnected" in the status bar, even after the correct password is entered.

Usual priority: MEDIUM. Email still works in a browser at https://outlook.office.com while this is fixed.

## First-line steps (L1)

1. Check the password is right by signing in to https://outlook.office.com in a browser. If that fails, the problem is the account, not Outlook. See "Reset a forgotten or expired Microsoft 365 password".
2. Close Outlook completely and restart the computer.
3. Clear the saved sign-in details: open Control Panel > Credential Manager > Windows Credentials, remove the entries that mention Outlook, Office or MicrosoftOffice, then open Outlook and sign in again.
4. In Outlook, go to File > Office Account, sign out, close every Office app, then open Outlook and sign in again.
5. Install pending Office updates: File > Office Account > Update Options > Update Now.

## Admin steps (L2)

1. Check that the user's licence still includes Exchange Online (Microsoft 365 admin centre > Users > Active users > the user > Licenses and apps).
2. If the password was changed recently, require the user to re-register MFA so every device signs in fresh.
3. Create a new Outlook profile: Control Panel > Mail > Show Profiles > Add.

## Escalate when

- Several users have the same problem at once. Check Health > Service health in the Microsoft 365 admin centre.
