# Knowledge base

Written fixes for the IT problems a small business raises most often. The AI triage reads these articles to suggest a fix for each ticket, so every suggested fix can be traced back to an article here.

## Articles

| Article | Category |
|---|---|
| [Reset a forgotten or expired Microsoft 365 password](password-reset.md) | ACCOUNT_ACCESS |
| [Set up MFA again after a new or lost phone](mfa-new-phone.md) | ACCOUNT_ACCESS |
| [Account locked or sign-in blocked](account-locked.md) | ACCOUNT_ACCESS |
| [Suspicious email or possible compromised account](phishing-or-compromised-account.md) | EMAIL |
| [Outlook keeps asking for a password](outlook-password-prompts.md) | EMAIL |
| [Email stuck in the Outbox or not sending](outlook-not-sending.md) | EMAIL |
| [Mailbox is full](mailbox-full.md) | EMAIL |
| [Get access to a shared mailbox](shared-mailbox-access.md) | EMAIL |
| [VPN will not connect](vpn-cannot-connect.md) | NETWORK_VPN |
| [VPN connected but shared drives are missing](vpn-no-shared-drives.md) | NETWORK_VPN |
| [Wi-Fi connected but no internet](wifi-no-internet.md) | NETWORK_VPN |
| [Printer shows as offline or jobs are stuck in the queue](printer-offline.md) | PRINTING |
| [Add a network printer](printer-add-network.md) | PRINTING |
| [No sound or microphone in Microsoft Teams](teams-audio.md) | SOFTWARE |
| [Laptop is slow or freezing](laptop-slow.md) | HARDWARE |
| [Request to install software or Microsoft 365 apps](software-install-request.md) | SOFTWARE |
| [OneDrive is not syncing](onedrive-not-syncing.md) | SOFTWARE |
| [Lost or stolen laptop or phone](lost-or-stolen-device.md) | HARDWARE |

## Format

Each article is a Markdown file that starts with four lines of details:

```
---
id: printer-offline
title: Printer shows as offline or jobs are stuck in the queue
category: PRINTING
keywords: printer offline, cannot print, print job stuck
---
```

- `id` matches the file name. It is what a ticket stores in `kbArticles`.
- `category` is one of the ticket categories: ACCOUNT_ACCESS, EMAIL, NETWORK_VPN, PRINTING, HARDWARE, SOFTWARE, OTHER.
- `keywords` are the words staff use when they describe the problem.

The body has the same four sections in every article: Symptoms (with the usual priority), First-line steps (L1), Admin steps (L2) and Escalate when. The levels match the escalation levels of the ticket API.

## Copying the articles to SharePoint

`scripts/export_kb_csv.py` writes every article to `microsoft-365/it-knowledge-base.csv`, one row per article, with a column for each section. A SharePoint list is created from that file with New list > From CSV. Run the script again after adding or changing an article.

## Loading the articles into Azure AI Search

`scripts/deploy_ai.py` reads every article in this folder, creates the search index and uploads them. Run it again after adding or changing an article.
