---
id: wifi-no-internet
title: Wi-Fi connected but no internet
category: NETWORK_VPN
keywords: Wi-Fi, wifi, no internet, connected no internet, cannot get online, slow internet, network down
---

## Symptoms

The computer shows as connected to Wi-Fi, but websites and email do not load.

Usual priority: HIGH if the user cannot work. URGENT if the whole office is offline.

## First-line steps (L1)

1. Ask whether other people or devices on the same network are also offline. If they are, the problem is the network, not this computer.
2. Turn Wi-Fi off and on again on the computer.
3. Restart the computer.
4. Forget the network and join it again: Settings > Network & internet > Wi-Fi > Manage known networks, select the network, choose Forget, then reconnect with the Wi-Fi password.
5. Open a Command Prompt and run `ipconfig /release`, then `ipconfig /renew`.
6. If the whole office is offline, restart the router: unplug it, wait 30 seconds, plug it back in and wait five minutes.

## Admin steps (L2)

1. Check the router or firewall status lights and its admin page for a fault on the internet line.
2. Check whether the computer has been given a valid IP address.

## Escalate when

- The whole office is still offline after the router restart. Contact the internet provider (L3).
