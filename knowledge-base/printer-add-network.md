---
id: printer-add-network
title: Add a network printer
category: PRINTING
keywords: add printer, install printer, connect to printer, new printer, printer not listed, printer driver
---

## Symptoms

The user needs to print to an office printer that is not yet set up on their computer, for example on a new laptop.

Usual priority: LOW. MEDIUM if the user has no other printer to use.

## First-line steps (L1)

1. Make sure the computer is on the office network or the VPN.
2. Open Settings > Bluetooth & devices > Printers & scanners and select Add device.
3. If the printer appears in the list, select Add device next to it.
4. If it does not appear, select "Add a new device manually", choose "Select a shared printer by name" and enter the path IT has given, for example `\\printserver\office-printer`.
5. Print a test page.

## Admin steps (L2)

1. If Windows asks for an administrator to install the driver, install it for the user.
2. If the printer is not shared from a server, add it by its IP address: "Add a printer using an IP address or hostname".
3. Set the printer as the default if the user asks.

## Escalate when

- No driver exists for the user's version of Windows. Contact the printer supplier (L3).
