---
id: password-reset
title: Reset a forgotten or expired Microsoft 365 password
category: ACCOUNT_ACCESS
keywords: forgot password, password expired, cannot sign in, wrong password, reset password
---

## Symptoms

The user has forgotten their password, or their password has expired, and they cannot sign in to Microsoft 365.

Usual priority: HIGH when the user cannot sign in at all. MEDIUM when they are still signed in on another device.

## First-line steps (L1)

1. Confirm who is asking. Call the user back on a number already on file, or confirm with their manager. Never reset a password from an email request alone.
2. Ask the user to try "Forgot my password" on the sign-in page. This works if self-service password reset is switched on for the organisation.
3. If that fails, pass the ticket to an IT admin.

## Admin steps (L2)

1. In the Microsoft 365 admin centre, go to Users > Active users.
2. Select the user, then select Reset password.
3. Choose to generate a password automatically and require the user to change it when they first sign in.
4. Give the temporary password to the user by phone or in person. Do not email it to the account that is locked out.

## Escalate when

- The reset succeeds and the user still cannot sign in. Check whether sign-in is blocked (see "Account locked or sign-in blocked").
- The user did not ask for the reset, or there are sign-ins they do not recognise. Treat it as a security incident (see "Suspicious email or possible compromised account").
