---
id: account-locked
title: Account locked or sign-in blocked
category: ACCOUNT_ACCESS
keywords: account locked, locked out, sign-in blocked, too many attempts, account disabled, your account has been locked
---

## Symptoms

The user sees "Your account has been locked" or "Your account has been blocked" when they sign in.

Usual priority: HIGH. The user cannot work.

## First-line steps (L1)

1. Ask which message the user sees. "Locked" usually follows several wrong passwords. "Blocked" means an admin has blocked sign-in.
2. For a lockout, ask the user to wait a few minutes and try again with the correct password. Check Caps Lock and the keyboard layout.
3. Ask whether an old password is saved on another device, such as a phone's mail app. Old saved passwords keep locking the account. Update or remove them.
4. If the user does not know the password, follow "Reset a forgotten or expired Microsoft 365 password".

## Admin steps (L2)

1. In the Microsoft 365 admin centre, go to Users > Active users and select the user.
2. Check the sign-in status. If sign-in is blocked, find out why before unblocking it. It may have been blocked on purpose, for example for a leaver or after a security incident.
3. To unblock, select Unblock sign-in and save.
4. If the account keeps locking, review the user's recent sign-ins in the Microsoft Entra admin centre for attempts from places the user does not recognise.

## Escalate when

- There are sign-in attempts from countries or devices the user does not recognise. Treat it as a security incident.
- The account locks again within the hour after a password reset.
