---
id: vpn-cannot-connect
title: VPN will not connect
category: NETWORK_VPN
keywords: VPN, cannot connect to VPN, VPN error, remote access, working from home, VPN keeps dropping, VPN disconnects
---

## Symptoms

The user cannot connect to the company VPN, or the VPN connects and then drops.

Usual priority: HIGH when the user works remotely and needs the VPN to do their job. MEDIUM otherwise.

## First-line steps (L1)

1. Check the internet works without the VPN by opening a website. If it does not, fix the internet connection first (see "Wi-Fi connected but no internet").
2. Disconnect the VPN, wait ten seconds and connect again.
3. Check the username and password. If the password was changed recently, the VPN needs the new one.
4. Restart the computer and try again.
5. Try a different network, such as a phone hotspot. Some public and hotel Wi-Fi networks block VPN traffic.
6. Write down the exact error message or number if it still fails.

## Admin steps (L2)

1. Check the user's account is active and is in the group that is allowed to use the VPN.
2. Check whether other users can connect. If nobody can, the fault is at the office end: the firewall, the VPN service or the office internet line.
3. Reinstall or update the VPN client on the user's computer.

## Escalate when

- Nobody can connect. Contact the firewall or internet provider (L3).
- The VPN drops only for this user on every network they try.
