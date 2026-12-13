---
id: outlook-not-sending
title: Email stuck in the Outbox or not sending
category: EMAIL
keywords: Outlook, cannot send email, stuck in outbox, email not sending, working offline, attachment too large, undeliverable
---

## Symptoms

Messages stay in the Outbox, or the user gets an "Undeliverable" message back.

Usual priority: HIGH if the user cannot send any email. MEDIUM if only one message is affected.

## First-line steps (L1)

1. Check the status bar at the bottom of Outlook. If it says "Working Offline", go to the Send / Receive tab and turn off Work Offline.
2. Check the internet connection by opening a website.
3. Look at the stuck message. If it has a large attachment, move it to Drafts, remove the attachment and share the file as a OneDrive link instead.
4. Try sending a short test message from https://outlook.office.com. If that works, the problem is Outlook on this computer: restart Outlook, then restart the computer.
5. If the user gets an "Undeliverable" message, read the reason in it. A wrong address is the most common cause.

## Admin steps (L2)

1. If the message says the mailbox is full, see "Mailbox is full".
2. If the message says the user is blocked from sending, the account may have been used to send spam. See "Suspicious email or possible compromised account".

## Escalate when

- Nobody in the organisation can send email. Check Health > Service health in the Microsoft 365 admin centre and raise it with Microsoft support.
