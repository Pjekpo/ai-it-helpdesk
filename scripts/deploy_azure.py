# Creates (or reuses) the Azure web app and SQL database for the ticket API, then switches on the Deploy stage. Run: python scripts/deploy_azure.py
#
# Safe to run more than once: anything that already exists is left alone.
# Nothing is created until you type "yes" at the summary.
# Needs the Azure CLI, signed in with: az login

import getpass
import hashlib
import json
import os
import re
import secrets
import shutil
import subprocess
import sys
from pathlib import Path

# ----------------------------------------------------------------- settings
RESOURCE_GROUP = "rg-ai-it-helpdesk"   # only used if a new plan or SQL server has to be created
LOCATION = ""                          # blank = same region as your existing plan or SQL server
DATABASE_NAME = "helpdesk"
WEB_APP_PREFIX = "uf-helpdesk-api"
NEW_PLAN_NAME = "plan-ai-it-helpdesk"
NEW_PLAN_SKU = "F1"                    # Free tier. Only used if you have no Linux App Service plan
NEW_SQL_ADMIN = "helpdeskadmin"        # only used if a new SQL server has to be created
FALLBACK_LOCATION = "uksouth"          # only used if LOCATION is blank and nothing exists yet
SERVICE_CONNECTION = "helpdesk-azure"  # must match azureServiceConnection in azure-pipelines.yml
ENVIRONMENT = "helpdesk-production"    # must match the environment in azure-pipelines.yml
# ---------------------------------------------------------------------------

REPO_ROOT = Path(__file__).resolve().parent.parent
PIPELINE_FILE = REPO_ROOT / "azure-pipelines.yml"
API_KEY_SETTING = "HELPDESK_API_KEY"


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
        # az.cmd is a thin wrapper around the Python that ships with the CLI. Calling that Python
        # directly stops cmd.exe from mangling special characters in passwords.
        bundled_python = Path(az_path).resolve().parent.parent / "python.exe"
        if bundled_python.exists():
            return [str(bundled_python), "-IBm", "azure.cli"]
    return [az_path]


AZ = []


def az(*args, check=True, parse=True):
    """Runs one Azure CLI command and returns its JSON output."""
    command = AZ + list(args) + (["--output", "json"] if parse else [])
    result = subprocess.run(command, capture_output=True, text=True, encoding="utf-8", errors="replace")
    if result.returncode != 0:
        if check:
            raise AzError(result.stderr.strip() or result.stdout.strip() or "az " + " ".join(args[:3]) + " failed")
        return None
    if not parse:
        return result.stdout
    output = result.stdout.strip()
    return json.loads(output) if output else None


def region(value):
    """'Sweden Central' and 'swedencentral' are the same region."""
    return (value or "").replace(" ", "").lower()


def is_linux(plan):
    return bool(plan.get("reserved")) or "linux" in (plan.get("kind") or "").lower()


def sku_of(plan):
    return (plan.get("sku") or {}).get("name") or "?"


def describe_subscription(account):
    """Prints which subscription is in use and whether it can charge a card."""
    print("Subscription: " + account.get("name", "?"))
    details = az("rest", "--method", "get", "--url",
                 "https://management.azure.com/subscriptions/" + account["id"] + "?api-version=2022-12-01",
                 check=False)
    policies = (details or {}).get("subscriptionPolicies") or {}
    if policies.get("spendingLimit") == "On":
        print("Spending limit: On. This subscription can only use its credit, it cannot charge your card.")
    elif policies.get("spendingLimit") == "Off":
        print("Spending limit: Off. Anything that is not free is charged to your card.")


def choose(items, same_region_as):
    """Picks the item in the wanted region if there is one, otherwise the first."""
    for item in items:
        if same_region_as and region(item.get("location")) == same_region_as:
            return item
    return items[0] if items else None


def ask_new_password(login):
    print()
    print("A new SQL server needs an admin password (login: " + login + ").")
    print("Use at least 12 characters with upper case, lower case and a digit. Keep it somewhere safe.")
    while True:
        first = getpass.getpass("New password: ")
        kinds = sum(bool(re.search(pattern, first)) for pattern in (r"[a-z]", r"[A-Z]", r"[0-9]", r"[^a-zA-Z0-9]"))
        if len(first) < 12 or kinds < 3 or login.lower() in first.lower():
            print("Too weak. Try again.")
            continue
        if getpass.getpass("Type it again: ") != first:
            print("The two passwords did not match. Try again.")
            continue
        return first


def ask_existing_password(login, server_name):
    print()
    print("The web app signs in to the database as '" + login + "' on " + server_name + ".")
    print("If you have forgotten that password: Azure portal > the SQL server > Reset password.")
    while True:
        password = getpass.getpass("Password for " + login + ": ")
        if password:
            return password


def update_pipeline_file(web_app_name):
    """Points the pipeline at the web app and switches the Deploy stage on."""
    with open(PIPELINE_FILE, "r", encoding="utf-8", newline="") as handle:
        original = handle.read()
    updated = re.sub(r"(?m)^([ \t]*webAppName:[ \t]*)[^\r\n]*", lambda match: match.group(1) + web_app_name,
                     original, count=1)
    updated = re.sub(r"(?s)(-[ \t]*name:[ \t]*deploy\b.*?default:[ \t]*)false", r"\1true", updated, count=1)
    if "webAppName: " + web_app_name not in updated or not re.search(
            r"(?s)name:[ \t]*deploy\b.*?default:[ \t]*true", updated):
        stop("Could not update azure-pipelines.yml. Set webAppName to " + web_app_name
             + " and the deploy default to true by hand.")
    if updated != original:
        with open(PIPELINE_FILE, "w", encoding="utf-8", newline="") as handle:
            handle.write(updated)
        return True
    return False


def main():
    global AZ
    AZ = find_az()

    print("Ticket API: Azure setup")
    print("=======================")
    account = az("account", "show", check=False)
    if not account:
        stop("You are not signed in to Azure. Run:  az login   then run this script again.")
    describe_subscription(account)
    suffix = hashlib.sha1(account["id"].encode("utf-8")).hexdigest()[:6]
    web_app_name = WEB_APP_PREFIX + "-" + suffix

    print("Looking at what you already have...")
    plans = az("appservice", "plan", "list") or []
    servers = [s for s in (az("sql", "server", "list") or []) if s.get("administratorLogin")]
    existing_app = next((a for a in (az("webapp", "list") or []) if a.get("name") == web_app_name), None)

    # Decide what to reuse and what to create.
    linux_plans = [p for p in plans if is_linux(p)]
    wanted_region = region(LOCATION)
    plan = choose(linux_plans, wanted_region or (region(servers[0].get("location")) if servers else ""))
    server = choose(servers, wanted_region or (region(plan.get("location")) if plan else ""))
    location = (wanted_region or region((plan or {}).get("location")) or region((server or {}).get("location"))
                or FALLBACK_LOCATION)
    needs_group = plan is None or server is None

    if existing_app:
        app_group = existing_app["resourceGroup"]
    elif plan:
        app_group = plan["resourceGroup"]
    else:
        app_group = RESOURCE_GROUP
    server_name = server["name"] if server else "sql-ai-it-helpdesk-" + suffix
    server_group = server["resourceGroup"] if server else RESOURCE_GROUP
    sql_login = server["administratorLogin"] if server else NEW_SQL_ADMIN
    databases = az("sql", "db", "list", "-g", server_group, "-s", server_name) if server else []
    database_exists = any(d.get("name") == DATABASE_NAME for d in databases or [])

    print()
    print("Plan")
    print("----")
    if needs_group:
        print("CREATE  resource group    " + RESOURCE_GROUP + " (" + location + ")")
    if plan:
        print("REUSE   App Service plan  " + plan["name"] + " (Linux, " + sku_of(plan) + ", "
              + region(plan.get("location")) + "). No extra plan cost.")
    else:
        note = "Free tier." if NEW_PLAN_SKU.upper() == "F1" else "PAID tier: uses credit or your card."
        print("CREATE  App Service plan  " + NEW_PLAN_NAME + " (Linux, " + NEW_PLAN_SKU + ", " + location + "). " + note)
    print(("REUSE   " if existing_app else "CREATE  ") + "web app           " + web_app_name + " (Java 21)")
    if server:
        print("REUSE   SQL server        " + server_name)
    else:
        print("CREATE  SQL server        " + server_name + " (" + location + "). The server itself is free.")
    if database_exists:
        print("REUSE   SQL database      " + DATABASE_NAME)
    else:
        print("CREATE  SQL database      " + DATABASE_NAME
              + " on the free offer. It pauses at the monthly free limit and never bills.")
    print("ALLOW   Azure services through the SQL server firewall, so the web app can reach the database")
    print("SET     5 environment variables on the web app (profile, database URL, login, password, API key)")
    print("EDIT    azure-pipelines.yml: webAppName and deploy = true")
    print()
    if input("Type yes to continue: ").strip().lower() != "yes":
        stop("Nothing was changed.")

    sql_password = ask_existing_password(sql_login, server_name) if server else ask_new_password(sql_login)
    print()

    if needs_group:
        print("Creating resource group...")
        az("group", "create", "-n", RESOURCE_GROUP, "-l", location)

    if plan is None:
        print("Creating App Service plan (" + NEW_PLAN_SKU + ")...")
        try:
            plan = az("appservice", "plan", "create", "-g", RESOURCE_GROUP, "-n", NEW_PLAN_NAME,
                      "--is-linux", "--sku", NEW_PLAN_SKU, "-l", location)
        except AzError as error:
            print(str(error))
            stop("The App Service plan could not be created in " + location + ". If the message above is about "
                 "quota, set LOCATION at the top of this script to another region and run it again.")

    if existing_app is None:
        print("Creating web app...")
        runtimes = az("webapp", "list-runtimes", "--os-type", "linux", check=False) or []
        runtime = next((r for r in runtimes if isinstance(r, str) and r.upper().startswith("JAVA") and "21" in r),
                       "JAVA:21-java21")
        az("webapp", "create", "-g", app_group, "-p", plan["id"], "-n", web_app_name, "--runtime", runtime)
    az("webapp", "update", "-g", app_group, "-n", web_app_name, "--https-only", "true", check=False)
    az("webapp", "log", "config", "-g", app_group, "-n", web_app_name,
       "--docker-container-logging", "filesystem", check=False)

    if server is None:
        print("Creating SQL server...")
        server = az("sql", "server", "create", "-g", RESOURCE_GROUP, "-n", server_name, "-l", location,
                    "--admin-user", sql_login, "--admin-password", sql_password)

    rules = az("sql", "server", "firewall-rule", "list", "-g", server_group, "-s", server_name) or []
    if not any(r.get("startIpAddress") == "0.0.0.0" and r.get("endIpAddress") == "0.0.0.0" for r in rules):
        print("Allowing Azure services through the SQL firewall...")
        az("sql", "server", "firewall-rule", "create", "-g", server_group, "-s", server_name,
           "-n", "AllowAllWindowsAzureIps", "--start-ip-address", "0.0.0.0", "--end-ip-address", "0.0.0.0")

    if not database_exists:
        print("Creating the free SQL database (this can take a minute or two)...")
        try:
            az("sql", "db", "create", "-g", server_group, "-s", server_name, "-n", DATABASE_NAME,
               "-e", "GeneralPurpose", "-f", "Gen5", "-c", "2", "--compute-model", "Serverless",
               "--use-free-limit", "--free-limit-exhaustion-behavior", "AutoPause",
               "--backup-storage-redundancy", "Local")
        except AzError as error:
            print(str(error))
            stop("The free database could not be created, and this script will not pick a paid one for you.")

    print("Saving the web app's environment variables...")
    current = az("webapp", "config", "appsettings", "list", "-g", app_group, "-n", web_app_name) or []
    api_key = next((s.get("value") for s in current if s.get("name") == API_KEY_SETTING and s.get("value")), None)
    host = server.get("fullyQualifiedDomainName") or server_name + ".database.windows.net"
    settings = {
        "SPRING_PROFILES_ACTIVE": "azure",
        "AZURE_SQL_URL": "jdbc:sqlserver://" + host + ":1433;database=" + DATABASE_NAME
                         + ";encrypt=true;trustServerCertificate=false;loginTimeout=30;",
        "AZURE_SQL_USERNAME": sql_login,
        "AZURE_SQL_PASSWORD": sql_password,
        API_KEY_SETTING: api_key or secrets.token_urlsafe(32),
    }
    # The output would echo the secrets, so it is thrown away.
    az("webapp", "config", "appsettings", "set", "-g", app_group, "-n", web_app_name,
       "--settings", *[name + "=" + value for name, value in settings.items()], parse=False)

    changed = update_pipeline_file(web_app_name)
    app = az("webapp", "show", "-g", app_group, "-n", web_app_name) or {}
    url = "https://" + (app.get("defaultHostName") or web_app_name + ".azurewebsites.net")

    print()
    print("Done. Azure is ready.")
    print("azure-pipelines.yml " + ("was updated." if changed else "was already up to date."))
    print()
    print("Next, in Azure DevOps (project ai-it-helpdesk):")
    print("  1. Pipelines > Environments > Create environment. Name: " + ENVIRONMENT + ". Resource: None.")
    print("  2. Project settings > Service connections > New service connection > Azure Resource Manager.")
    print("     Identity type: App registration (automatic). Credential: Workload identity federation.")
    print("     Scope: Subscription. Resource group: " + app_group + ". Name: " + SERVICE_CONNECTION + ".")
    print("     Tick 'Grant access permission to all pipelines', then Save.")
    print("Then commit and push. The pipeline will test, build and deploy.")
    print()
    print("When the Deploy stage is green, open:")
    print("  " + url + "/actuator/health")
    print("  " + url + "/swagger-ui.html")
    print("Your API key is in the Azure portal: the web app > Environment variables > " + API_KEY_SETTING + ".")
    print("Logs, if the app does not start:  az webapp log tail -g " + app_group + " -n " + web_app_name)


if __name__ == "__main__":
    try:
        main()
    except AzError as error:
        print()
        print(str(error))
        stop("An Azure command failed. Fix the problem above and run the script again. Finished steps are skipped.")
    except KeyboardInterrupt:
        stop("Cancelled.")
