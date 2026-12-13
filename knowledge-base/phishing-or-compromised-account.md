---
id: phishing-or-compromised-account
title: Suspicious email or possible compromised account
category: EMAIL
keywords: phishing, suspicious email, clicked a link, entered password, hacked, compromised account, spam sent from my account, scam
---

## Symptoms

The user received a suspicious email, clicked a link in one, entered their password on a page they do not trust, or contacts report strange emails sent from the user's address.

Usual priority: URGENT if the user clicked a link, opened an attachment or entered their password, or if emails are being sent from their account. LOW if they only received the email and did nothing with it.

## First-line steps (L1)

1. Tell the user not to click anything else in the email and not to forward it to colleagues.
2. If they only received it: ask them to report it with the Report button in Outlook, then delete it.
3. If they clicked, opened an attachment or entered a password: pass the ticket to an IT admin straight away and tell the user to stop using the account until IT confirms it is safe.

## Admin steps (L2)

1. Reset the user's password in the Microsoft 365 admin centre (Users > Active users > the user > Reset password).
2. In the Microsoft Entra admin centre, open the user, select Authentication methods, then Revoke sessions. This signs the account out everywhere.
3. On the same page, remove any authentication method the user does not recognise and require them to re-register MFA.
4. Check the mailbox for forwarding the user did not set up and remove it.
5. In Outlook on the web, open Settings > Mail > Rules and delete any rule the user did not create, for example rules that forward mail or move it to Junk or RSS folders.
6. Run a virus scan on the user's computer.

## Escalate when

- Money, bank details or customer data may have been sent to the attacker. Tell the business owner at once.
- More than one account is affected.
