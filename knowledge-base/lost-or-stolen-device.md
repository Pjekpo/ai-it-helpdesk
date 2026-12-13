---
id: lost-or-stolen-device
title: Lost or stolen laptop or phone
category: HARDWARE
keywords: lost laptop, stolen laptop, lost phone, stolen phone, device missing, left laptop on train
---

## Symptoms

The user reports that a laptop or phone used for work has been lost or stolen.

Usual priority: URGENT. Company email and files may be open to whoever has the device.

## First-line steps (L1)

1. Record when and where the device was last seen, and what was on it.
2. Pass the ticket to an IT admin straight away. Do not wait to see whether the device turns up.
3. If it was stolen, ask the user to report it to the police and pass on the crime reference number.

## Admin steps (L2)

1. Reset the user's password in the Microsoft 365 admin centre (Users > Active users > the user > Reset password).
2. In the Microsoft Entra admin centre, open the user, select Authentication methods, then Revoke sessions. This signs the account out on every device.
3. If the lost device was the user's MFA phone, select Require re-register multifactor authentication.
4. If the device is managed with Microsoft Intune, wipe or retire it from the Intune admin centre.
5. Tell the business owner. If personal data about customers or staff was on the device, they must decide whether it has to be reported.

## Escalate when

- The device held customer data and was not encrypted. Escalate to the business owner at once.
