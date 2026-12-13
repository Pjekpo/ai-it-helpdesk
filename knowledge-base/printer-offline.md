---
id: printer-offline
title: Printer shows as offline or jobs are stuck in the queue
category: PRINTING
keywords: printer offline, cannot print, print job stuck, print queue, nothing prints, printer not responding, print spooler
---

## Symptoms

The printer shows as "Offline" in Windows, or documents sit in the print queue and nothing prints.

Usual priority: MEDIUM. HIGH if it is the only printer and printing is needed for work today.

## First-line steps (L1)

1. Check the printer is switched on, shows no error on its screen, and has paper and toner.
2. Check the printer's network cable or Wi-Fi connection. Turn the printer off, wait 30 seconds and turn it on again.
3. On the computer, open Settings > Bluetooth & devices > Printers & scanners, select the printer and open the print queue. Cancel every stuck document.
4. In the print queue window, open the Printer menu and make sure "Use Printer Offline" is not ticked.
5. Restart the Print Spooler: press Windows + R, type `services.msc`, find Print Spooler, right-click it and choose Restart.
6. Print a test page.

## Admin steps (L2)

1. Check whether other users can print to the same printer. If nobody can, the fault is the printer or the print server.
2. Remove the printer from the computer and add it again (see "Add a network printer").
3. Reinstall the printer driver from the manufacturer's website.

## Escalate when

- The printer shows a hardware error or will not power on. Contact the printer supplier (L3).
