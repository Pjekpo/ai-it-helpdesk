# Creates the Azure identity behind the Azure DevOps service connection, for when the automatic option fails. Run: python scripts/service_connection.py
#
# Before running it, start the connection in Azure DevOps so you have an Issuer and a Subject identifier:
#   Project settings > Service connections > New service connection > Azure Resource Manager
#   Identity type: App registration or managed identity (manual). Credential: Workload identity federation.
#   Name it, select Next, and leave that page open.
# No password or secret is created. Safe to run more than once.

import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

# ----------------------------------------------------------------- settings
APP_NAME = "ai-it-helpdesk-pipeline"   # the identity the pipeline signs in as
WEB_APP_PREFIX = "uf-helpdesk-api"     # used to find the resource group to grant access to
ROLE = "Contributor"
# ---------------------------------------------------------------------------


class AzError(Exception):
    """An Azure CLI command failed."""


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
        # Calling the CLI's own Python directly keeps cmd.exe from mangling quotes in the JSON below.
        bundled_python = Path(az_path).resolve().parent.parent / "python.exe"
        if bundled_python.exists():
            return [str(bundled_python), "-IBm", "azure.cli"]
    return [az_path]


AZ = []


def az(*args, check=True):
    """Runs one Azure CLI command and returns its JSON output."""
    result = subprocess.run(AZ + list(args) + ["--output", "json"], capture_output=True, text=True,
                            encoding="utf-8", errors="replace")
    if result.returncode != 0:
        if check:
            raise AzError(result.stderr.strip() or result.stdout.strip() or "az " + " ".join(args[:3]) + " failed")
        return None
    output = result.stdout.strip()
    return json.loads(output) if output else None


def main():
    global AZ
    AZ = find_az()

    print("Service connection: Azure identity")
    print("==================================")
    account = az("account", "show", check=False)
    if not account:
        stop("You are not signed in to Azure. Run:  az login   then run this script again.")
    apps = [a for a in (az("webapp", "list") or []) if (a.get("name") or "").startswith(WEB_APP_PREFIX)]
    if not apps:
        stop("No web app starting with " + WEB_APP_PREFIX + " was found. Run scripts/deploy_azure.py first.")
    group = apps[0]["resourceGroup"]
    scope = "/subscriptions/" + account["id"] + "/resourceGroups/" + group

    print("Paste the two values shown on the Azure DevOps page.")
    issuer = input("Issuer: ").strip()
    subject = input("Subject identifier: ").strip()
    if not issuer.lower().startswith("https://") or not subject:
        stop("The Issuer must start with https:// and the Subject identifier cannot be empty.")

    print()
    print("Plan")
    print("----")
    print("CREATE  app registration  " + APP_NAME + " (the identity the pipeline signs in as, with no secret)")
    print("GRANT   " + ROLE + " on resource group " + group + " only")
    print("TRUST   sign-ins from that one Azure DevOps service connection")
    print()
    if input("Type yes to continue: ").strip().lower() != "yes":
        stop("Nothing was changed.")
    print()

    app = next((a for a in (az("ad", "app", "list", "--display-name", APP_NAME) or [])
                if a.get("displayName") == APP_NAME), None)
    if app is None:
        print("Creating the app registration...")
        app = az("ad", "app", "create", "--display-name", APP_NAME, "--sign-in-audience", "AzureADMyOrg")
    principal = az("ad", "sp", "show", "--id", app["appId"], check=False)
    if principal is None:
        print("Creating its service principal...")
        principal = az("ad", "sp", "create", "--id", app["appId"])

    existing_roles = az("role", "assignment", "list", "--assignee", principal["id"], "--scope", scope,
                        "--role", ROLE, check=False) or []
    if not existing_roles:
        print("Granting " + ROLE + " on " + group + "...")
        az("role", "assignment", "create", "--assignee-object-id", principal["id"],
           "--assignee-principal-type", "ServicePrincipal", "--role", ROLE, "--scope", scope)

    credentials = az("ad", "app", "federated-credential", "list", "--id", app["id"]) or []
    if not any(c.get("issuer") == issuer and c.get("subject") == subject for c in credentials):
        print("Adding the trust for the Azure DevOps service connection...")
        az("ad", "app", "federated-credential", "create", "--id", app["id"], "--parameters", json.dumps({
            "name": "azure-devops-" + str(len(credentials) + 1),
            "issuer": issuer,
            "subject": subject,
            "description": "Azure DevOps service connection for the ai-it-helpdesk pipeline",
            "audiences": ["api://AzureADTokenExchange"],
        }))

    print()
    print("Done. Type these into the Azure DevOps page, then select 'Verify and save':")
    print("  Subscription ID:       " + account["id"])
    print("  Subscription name:     " + account.get("name", ""))
    print("  Service Principal Id:  " + app["appId"])
    print("  Tenant Id:             " + account.get("tenantId", ""))
    print("If Azure DevOps offers a resource group, pick " + group + ".")
    print("If 'Verify and save' fails straight away, wait a minute and try it again.")


if __name__ == "__main__":
    try:
        main()
    except AzError as error:
        print()
        print(str(error))
        stop("An Azure command failed. Fix the problem above and run the script again. Finished steps are skipped.")
    except KeyboardInterrupt:
        stop("Cancelled.")
