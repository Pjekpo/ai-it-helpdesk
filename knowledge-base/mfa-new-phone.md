---
id: mfa-new-phone
title: Set up MFA again after a new or lost phone
category: ACCOUNT_ACCESS
keywords: MFA, multi-factor authentication, Authenticator app, new phone, lost phone, verification code, cannot approve sign-in
---

## Symptoms

The user has a new phone, has lost their phone, or has reinstalled the Microsoft Authenticator app, and can no longer approve sign-ins or receive a verification code.

Usual priority: HIGH. The user cannot sign in anywhere that asks for MFA.

## First-line steps (L1)

1. Confirm who is asking, by phone or through their manager.
2. Ask whether the user still has the old phone. If they do, they can sign in with it and add the new phone themselves at https://mysignins.microsoft.com/security-info.
3. If the old phone is gone, pass the ticket to an IT admin.

## Admin steps (L2)

1. In the Microsoft Entra admin centre, go to Entra ID > Users and select the user.
2. Select Authentication methods.
3. Select Require re-register multifactor authentication. The user is asked to set up MFA again at their next sign-in.
4. If the user needs to get in straight away, select Add authentication method > Temporary Access Pass and give them the pass by phone. It is a time-limited passcode.
5. If the phone was lost or stolen, also select Revoke sessions.

## Escalate when

- The phone was stolen and it held company data (see "Lost or stolen laptop or phone").
- The user is asked for MFA again and again after re-registering. A Conditional Access policy may need checking.
