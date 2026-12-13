# Shows which Azure OpenAI models your subscription is allowed to use. Read-only: it changes nothing. Run: python scripts/check_ai_quota.py

import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

# ----------------------------------------------------------------- settings
REGIONS = ["swedencentral", "uksouth"]   # regions to check, first one preferred
MAX_ROWS = 14                            # longest list to print per region
# ---------------------------------------------------------------------------


def stop(message):
    print()
    print("STOPPED: " + message)
    sys.exit(1)


def find_az():
    """Returns the command that runs the Azure CLI on this machine."""
    az_path = shutil.which("az")
    if az_path is None and os.name == "nt":
        default = Path(r"C:\Program Files\Microsoft SDKs\Azure\CLI2\wbin\az.cmd")
        if default.exists():
            az_path = str(default)
    if az_path is None:
        stop("The Azure CLI (az) was not found. Install it, then run this script again.")
    if os.name == "nt":
        bundled_python = Path(az_path).resolve().parent.parent / "python.exe"
        if bundled_python.exists():
            return [str(bundled_python), "-IBm", "azure.cli"]
    return [az_path]


AZ = []


def az(*args):
    """Runs one read-only Azure CLI command. Returns (json, error text)."""
    result = subprocess.run(AZ + list(args) + ["--output", "json"], capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    if result.returncode != 0:
        lines = [line for line in (result.stderr or result.stdout).strip().splitlines() if line.strip()]
        return None, (lines[0][:160] if lines else "command failed")
    output = result.stdout.strip()
    return (json.loads(output) if output else None), None


def quota_name(entry):
    return ((entry.get("name") or {}).get("value")) or ""


def main():
    global AZ
    AZ = find_az()

    print("Azure OpenAI quota check (read-only)")
    print("====================================")
    account, _ = az("account", "show")
    if not account:
        stop("You are not signed in to Azure. Run:  az login   then run this script again.")
    details, _ = az("rest", "--method", "get", "--url",
                    "https://management.azure.com/subscriptions/" + account["id"] + "?api-version=2022-12-01")
    policies = (details or {}).get("subscriptionPolicies") or {}
    print("Subscription:   " + account.get("name", "?"))
    print("Offer type:     " + str(policies.get("quotaId", "unknown")))
    print("Spending limit: " + str(policies.get("spendingLimit", "unknown")))
    provider, _ = az("provider", "show", "-n", "Microsoft.CognitiveServices")
    state = (provider or {}).get("registrationState", "unknown")
    print("AI provider:    " + state)

    usable_regions = []
    for region in REGIONS:
        print()
        print("Region " + region)
        print("-" * (7 + len(region)))
        usages, error = az("cognitiveservices", "usage", "list", "--location", region)
        if usages is None:
            print("Could not read the quota: " + error)
            continue
        openai = [u for u in usages if quota_name(u).startswith("OpenAI.")]
        with_quota = sorted((u for u in openai if (u.get("limit") or 0) > 0), key=quota_name)
        print(str(len(openai)) + " Azure OpenAI quota entries, " + str(len(with_quota)) + " with a limit above 0.")
        if not with_quota:
            continue
        usable_regions.append(region)
        small = [u for u in with_quota if any(word in quota_name(u).lower() for word in ("mini", "nano"))]
        embeddings = [u for u in with_quota if "embedding" in quota_name(u).lower()]
        for title, rows in (("Small chat models", small), ("Embedding models", embeddings)):
            print(title + ":" + ("" if rows else " none"))
            for usage in rows[:MAX_ROWS]:
                print("  " + quota_name(usage).ljust(52) + " limit " + str(int(usage.get("limit") or 0)))
            if len(rows) > MAX_ROWS:
                print("  ... and " + str(len(rows) - MAX_ROWS) + " more")

    print()
    services, _ = az("resource", "list", "--resource-type", "Microsoft.Search/searchServices")
    if services:
        print("Azure AI Search services you already have: " + ", ".join(
            s.get("name", "?") + " (" + str((s.get("sku") or {}).get("name", "?")) + ")" for s in services))
    else:
        print("Azure AI Search services you already have: none")

    print()
    print("Result")
    print("------")
    if usable_regions:
        print("This subscription CAN use Azure OpenAI in: " + ", ".join(usable_regions))
    elif state != "Registered":
        print("No quota could be read yet, because the AI provider is '" + state + "'.")
        print("Registering it is free and creates nothing:  az provider register -n Microsoft.CognitiveServices")
        print("Wait two minutes, then run this script again.")
    else:
        print("This subscription has NO Azure OpenAI quota in the regions checked.")


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        stop("Cancelled.")
