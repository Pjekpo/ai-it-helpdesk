# Creates a small AKS cluster, runs the ticket API on it and tests it, or deletes it all again. Run: python scripts/deploy_aks.py up   then   python scripts/deploy_aks.py down
#
# AKS costs money while it exists (one small VM, one load balancer, one public IP). Run "up" only when you are about to record the demo and "down" straight after.
# Nothing is created or deleted until you type "yes" at the summary.
# Needs the Azure CLI, signed in with: az login. Run scripts/deploy_azure.py first (the cluster goes in the same region as the web app).
# Needs the image on ghcr.io, built by the "Build image" GitHub Action and set to public once (see the README).
# No kubectl or Docker needed: kubectl commands run through "az aks command invoke".
# The demo API key is random, saved to scripts/aks-demo-key.txt (git-ignored) and never printed.

import json
import os
import secrets
import shutil
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

# ----------------------------------------------------------------- settings
RESOURCE_GROUP = "rg-helpdesk-aks"       # everything for the demo lives in here, so "down" deletes it all
CLUSTER = "aks-helpdesk"
WEB_APP_PREFIX = "uf-helpdesk-api"       # must match deploy_azure.py
LOCATION = ""                            # blank = same region as the web app
IMAGE_REPO = "pjekpo/ai-it-helpdesk-api"  # must match .github/workflows/build-image.yml and k8s/deployment.yaml
IMAGE_TAG = "latest"
# VM sizes to try, cheapest first. The first one your subscription can use is picked.
VM_SIZES = ["Standard_B2s", "Standard_B2ps_v2", "Standard_B2as_v2", "Standard_D2as_v5", "Standard_D2s_v3"]
PROVIDERS = ["Microsoft.ContainerService", "Microsoft.Compute", "Microsoft.Network"]
TAG = "created-by=deploy_aks.py"
# ---------------------------------------------------------------------------

REPO_ROOT = Path(__file__).resolve().parent.parent
K8S_FOLDER = REPO_ROOT / "k8s"
KEY_FILE = Path(__file__).resolve().parent / "aks-demo-key.txt"
AZ = []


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
        bundled_python = Path(az_path).resolve().parent.parent / "python.exe"
        if bundled_python.exists():
            return [str(bundled_python), "-IBm", "azure.cli"]
    return [az_path]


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
    return (value or "").replace(" ", "").lower()


def first_line(error):
    lines = [line.strip() for line in str(error).splitlines() if line.strip()]
    return lines[0][:300] if lines else "no details given"


def ask_yes():
    return input("Type yes to continue: ").strip().lower() == "yes"


# ------------------------------------------------------------------ pieces
def image_is_public(repo=IMAGE_REPO, tag=IMAGE_TAG, opener=urllib.request.urlopen):
    """True if ghcr.io lets anyone pull the image, which is what the cluster needs."""
    try:
        with opener("https://ghcr.io/token?scope=repository:" + repo + ":pull", timeout=30) as response:
            token = json.load(response)["token"]
        request = urllib.request.Request(
            "https://ghcr.io/v2/" + repo + "/manifests/" + tag, method="HEAD",
            headers={"Authorization": "Bearer " + token,
                     "Accept": "application/vnd.oci.image.index.v1+json, application/vnd.oci.image.manifest.v1+json, "
                               "application/vnd.docker.distribution.manifest.v2+json"})
        with opener(request, timeout=30) as response:
            return response.status == 200
    except (urllib.error.URLError, KeyError, ValueError, OSError):
        return False


def usable_vm_size(location, candidates=VM_SIZES):
    """The first VM size that exists in the region and is not restricted for this subscription."""
    for size in candidates:
        skus = az("vm", "list-skus", "-l", location, "--size", size, "--resource-type", "virtualMachines", check=False) or []
        for sku in skus:
            if sku.get("name") == size and not any(r.get("reasonCode") for r in sku.get("restrictions") or []):
                return size
    return None


def ensure_providers():
    for provider in PROVIDERS:
        state = az("provider", "show", "-n", provider, check=False)
        if not state or state.get("registrationState") != "Registered":
            print("  Registering " + provider + " (free, one time)...")
            az("provider", "register", "-n", provider, "--wait", parse=False)


def kubectl(command, files=()):
    """Runs a kubectl command inside the cluster. Returns (exit code, output)."""
    args = ["aks", "command", "invoke", "-g", RESOURCE_GROUP, "-n", CLUSTER, "--command", command]
    for path in files:
        args += ["--file", str(path)]
    result = az(*args) or {}
    logs = (result.get("logs") or "").strip()
    if result.get("exitCode") is None:
        # Azure gave no exit code: the command did not finish (timed out or was still running).
        return 1, "The command did not finish (state: " + str(result.get("provisioningState")) + "). " + logs
    return int(result["exitCode"]), logs


def wait_for_address(attempts=30, pause=10, run=kubectl, sleep=time.sleep):
    """Polls until the load balancer has a public IP. Returns it, or None."""
    for _ in range(attempts):
        code, out = run("kubectl get service helpdesk-api -o jsonpath={.status.loadBalancer.ingress[0].ip}")
        if code == 0 and out.count(".") == 3 and out.replace(".", "").isdigit():
            return out
        sleep(pause)
    return None


def http(url, key=None, method="GET", body=None):
    """Returns (status, parsed JSON or None). Never prints the key."""
    headers = {"Content-Type": "application/json"}
    if key:
        headers["X-API-Key"] = key
    request = urllib.request.Request(url, method=method, headers=headers,
                                     data=json.dumps(body).encode() if body is not None else None)
    try:
        with urllib.request.urlopen(request, timeout=30, context=ssl.create_default_context()) as response:
            raw = response.read()
            return response.status, json.loads(raw) if raw else None
    except urllib.error.HTTPError as error:
        return error.code, None
    except (urllib.error.URLError, OSError):
        return 0, None


def smoke_test(base, key):
    """Health, key check and a ticket round trip. Returns a list of (name, passed)."""
    results = []
    status, body = http(base + "/actuator/health")
    results.append(("health is UP", status == 200 and (body or {}).get("status") == "UP"))
    results.append(("no key is refused (401)", http(base + "/api/tickets")[0] == 401))
    results.append(("key is accepted (200)", http(base + "/api/tickets", key)[0] == 200))
    status, ticket = http(base + "/api/tickets", key, "POST", {
        "title": "AKS demo ticket", "description": "Created by the smoke test on the Kubernetes cluster.",
        "requesterName": "Demo", "requesterEmail": "demo@example.com"})
    results.append(("ticket can be created", status == 201 and bool((ticket or {}).get("id"))))
    if ticket and ticket.get("id"):
        results.append(("ticket can be read back", http(base + "/api/tickets/" + str(ticket["id"]), key)[0] == 200))
    return results


# ------------------------------------------------------------------ commands
def up():
    print("Checking your Azure sign-in...")
    try:
        account = az("account", "show")
    except AzError:
        stop("Not signed in to Azure. Run: az login   then run this script again.")
    print("Subscription: " + account.get("name", "?"))

    web_app_name = next((a["name"] for a in (az("webapp", "list") or []) if a["name"].startswith(WEB_APP_PREFIX)), None)
    if not web_app_name:
        stop("The web app was not found. Run scripts/deploy_azure.py first.")
    app = next(a for a in az("webapp", "list") if a["name"] == web_app_name)
    location = region(LOCATION) or region(app.get("location"))

    if not image_is_public():
        stop("The image ghcr.io/" + IMAGE_REPO + ":" + IMAGE_TAG + " cannot be pulled without signing in.\n"
             "  1. Push the repo so the 'Build image' action runs and goes green (GitHub > Actions).\n"
             "  2. On GitHub open your profile > Packages > ai-it-helpdesk-api > Package settings > Change visibility > Public.\n"
             "  Then run this script again.")

    existing = az("aks", "show", "-g", RESOURCE_GROUP, "-n", CLUSTER, check=False)
    size = None if existing else usable_vm_size(location)
    if not existing and not size:
        stop("None of the VM sizes in VM_SIZES is available to your subscription in " + location + ".")

    print()
    if existing:
        print("The cluster " + CLUSTER + " already exists. This run redeploys the API onto it.")
    else:
        print("This will create, in resource group " + RESOURCE_GROUP + " (" + location + "):")
        print("  - an AKS cluster '" + CLUSTER + "' on the Free tier, 1 node of size " + size)
        print("  - a load balancer and public IP, created by Kubernetes for the API")
        print("It takes about 10 minutes and is billed per hour from your credit until you run:")
        print("  python scripts/deploy_aks.py down")
    print("Then it deploys ghcr.io/" + IMAGE_REPO + ":" + IMAGE_TAG + " and tests it.")
    print()
    if not ask_yes():
        stop("Cancelled. Nothing was created.")

    print("Preparing Azure...")
    ensure_providers()
    if not existing:
        az("group", "create", "-n", RESOURCE_GROUP, "-l", location, "--tags", TAG)
        print("Creating the cluster (about 5 to 10 minutes)...")
        try:
            az("aks", "create", "-g", RESOURCE_GROUP, "-n", CLUSTER, "-l", location, "--tier", "free",
               "--node-count", "1", "--node-vm-size", size, "--no-ssh-key", "--tags", TAG)
        except AzError as error:
            stop("The cluster could not be created: " + first_line(error)
                 + "\nRun 'python scripts/deploy_aks.py down' to remove anything half made.")

    key = secrets.token_urlsafe(24)
    KEY_FILE.write_text(key + "\n", encoding="utf-8")
    print("Deploying the API...")
    kubectl("kubectl delete secret helpdesk-api-key --ignore-not-found")
    code, out = kubectl("kubectl create secret generic helpdesk-api-key --from-literal=api-key=" + key)
    if code != 0:
        stop("The key secret could not be created: " + first_line(out))
    code, out = kubectl("kubectl apply -f deployment.yaml -f service.yaml",
                        [K8S_FOLDER / "deployment.yaml", K8S_FOLDER / "service.yaml"])
    if code != 0:
        stop("kubectl apply failed: " + first_line(out))
    code, out = kubectl("kubectl rollout restart deployment/helpdesk-api && kubectl rollout status deployment/helpdesk-api --timeout=300s")
    if code != 0:
        stop("The API did not become ready: " + first_line(out) + "\nIs the image public? Does the Build image action pass?")

    print("Waiting for the public address...")
    ip = wait_for_address()
    if not ip:
        stop("The load balancer got no public IP in 5 minutes.")
    base = "http://" + ip
    print("Testing " + base + " ...")
    results = smoke_test(base, key)
    for name, passed in results:
        print(("  PASS  " if passed else "  FAIL  ") + name)
    print()
    print("API address:  " + base)
    print("Swagger:      " + base + "/swagger-ui.html")
    print("API key:      saved in " + str(KEY_FILE) + " (not shown here)")
    if not all(passed for _, passed in results):
        stop("Some checks failed. Look at the cluster before recording.")
    print()
    print("Record the demo now. When you have finished, run:  python scripts/deploy_aks.py down")


def down():
    group = az("group", "show", "-n", RESOURCE_GROUP, check=False)
    if not group:
        print("Resource group " + RESOURCE_GROUP + " does not exist. Nothing to delete.")
        return
    if TAG.split("=")[0] not in (group.get("tags") or {}):
        stop("Resource group " + RESOURCE_GROUP + " was not created by this script, so it will not be deleted.")
    print("This will delete the resource group " + RESOURCE_GROUP + " and everything in it:")
    for item in az("resource", "list", "-g", RESOURCE_GROUP, check=False) or []:
        print("  - " + item.get("type", "?") + "  " + item.get("name", "?"))
    print("It does not touch the web app, the SQL database or the AI resources.")
    print()
    if not ask_yes():
        stop("Cancelled. Nothing was deleted.")
    print("Deleting (a few minutes)...")
    az("group", "delete", "-n", RESOURCE_GROUP, "--yes", parse=False)
    if az("group", "exists", "-n", RESOURCE_GROUP, parse=True) is False:
        print("Deleted. The cluster is gone and costs nothing now.")
    else:
        stop("The group still exists. Check the Azure portal.")
    if KEY_FILE.exists():
        KEY_FILE.unlink()


def main():
    if len(sys.argv) != 2 or sys.argv[1] not in ("up", "down"):
        stop("Usage: python scripts/deploy_aks.py up   or   python scripts/deploy_aks.py down")
    global AZ
    AZ = find_az()
    up() if sys.argv[1] == "up" else down()


if __name__ == "__main__":
    main()
