---
id: vpn-no-shared-drives
title: VPN connected but shared drives are missing
category: NETWORK_VPN
keywords: shared drive, network drive, mapped drive, cannot access files, drive disconnected, red cross on drive, VPN connected no files
---

## Symptoms

The VPN shows as connected, but mapped network drives show a red cross, or the user gets "Windows cannot access" when opening a shared folder.

Usual priority: HIGH if the user cannot reach the files they need to work. MEDIUM if only one folder is affected.

## First-line steps (L1)

1. Disconnect the VPN and connect again. Drives that were mapped before the VPN connected often stay disconnected until the user opens them.
2. Open File Explorer and double-click the drive. It may reconnect by itself.
3. Open a Command Prompt, run `ipconfig /flushdns`, then try the drive again.
4. Try opening the share by its full path in File Explorer, for example `\\server\share`.
5. Restart the computer, connect the VPN first, then open the drive.

## Admin steps (L2)

1. Check the user has permission to the shared folder.
2. Check the file server is running and other users can open the share.
3. Remap the drive for the user if the server name or share name has changed.

## Escalate when

- No user can reach the file server over the VPN, while users in the office can. The VPN or firewall rules need checking (L3).
