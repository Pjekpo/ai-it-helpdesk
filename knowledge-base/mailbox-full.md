---
id: mailbox-full
title: Mailbox is full
category: EMAIL
keywords: mailbox full, quota exceeded, storage full, cannot receive email, mailbox size limit
---

## Symptoms

The user gets a warning that the mailbox is almost full, or can no longer send or receive email because it is over its size limit.

Usual priority: HIGH once email has stopped. LOW while it is only a warning.

## First-line steps (L1)

1. Empty the Deleted Items and Junk Email folders.
2. In Outlook, sort the Inbox and Sent Items by size and delete or save the largest messages. Large attachments use most of the space.
3. Ask the user to save attachments they need to OneDrive, then delete the emails.

## Admin steps (L2)

1. Check the mailbox size in the Exchange admin centre under Recipients > Mailboxes.
2. Turn on the archive mailbox for the user: select the mailbox, open Others, then Manage mailbox archive. Older mail can then be moved out of the main mailbox.

## Escalate when

- The mailbox is still over its limit after clean-up and archiving. A different licence may be needed, which is a decision for the business owner.
