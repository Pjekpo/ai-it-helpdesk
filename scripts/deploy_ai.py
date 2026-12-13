# Creates the Azure AI resources for ticket triage (Azure OpenAI and Azure AI Search), loads the knowledge base and switches AI triage on for the web app. Run: python scripts/deploy_ai.py
#
# Safe to run more than once: anything that already exists is left alone, and the knowledge base is reloaded.
# Run it again after adding or changing an article in knowledge-base/.
# Nothing is created until you type "yes" at the summary.
# Needs the Azure CLI, signed in with: az login. Run scripts/deploy_azure.py first.

import hashlib
import json
import os
import re
import shutil
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

# ----------------------------------------------------------------- settings
LOCATION = ""                            # blank = same region as the web app
WEB_APP_PREFIX = "uf-helpdesk-api"       # must match deploy_azure.py
AI_ACCOUNT_PREFIX = "uf-helpdesk-ai"
SEARCH_PREFIX = "uf-helpdesk-search"
SEARCH_INDEX = "helpdesk-kb"
CHAT_DEPLOYMENT = "triage-chat"
EMBEDDING_DEPLOYMENT = "kb-embedding"
# Chat models to try, best first, with the version to ask for if Azure does not say which is current.
# The first one your subscription can deploy is used.
CHAT_MODELS = [
    ("gpt-5.4-mini", "2026-03-17"),
    ("gpt-5-mini", "2025-08-07"),
    ("gpt-5.4-nano", "2026-03-17"),
    ("gpt-5-nano", "2025-08-07"),
    ("gpt-4.1-mini", "2025-04-14"),
    ("gpt-4.1-nano", "2025-04-14"),
]
EMBEDDING_MODEL = ("text-embedding-3-small", "1")
DEPLOYMENT_TYPE = "GlobalStandard"       # pay per use, no fixed monthly charge
CAPACITY = 30                            # thousand tokens per minute for each deployment. Costs nothing by itself
# ---------------------------------------------------------------------------

REPO_ROOT = Path(__file__).resolve().parent.parent
KB_FOLDER = REPO_ROOT / "knowledge-base"
CATEGORIES = ["ACCOUNT_ACCESS", "EMAIL", "NETWORK_VPN", "PRINTING", "HARDWARE", "SOFTWARE", "OTHER"]  # TicketCategory.java
PRIORITIES = ["LOW", "MEDIUM", "HIGH", "URGENT"]                                                      # TicketPriority.java
SEARCH_API = "2024-07-01"                # must match AzureAiSearchKnowledgeBase.java
ARM_SEARCH_API = "2023-11-01"
PROVIDERS = ["Microsoft.CognitiveServices", "Microsoft.Search"]
TEST_TICKET = ("MFA code never arrives",
               "I changed my phone and the Authenticator app no longer shows my work account.")


class AzError(Exception):
    """An Azure CLI command failed."""


class HttpError(Exception):
    """A call to Azure OpenAI or Azure AI Search failed."""

    def __init__(self, status, message):
        super().__init__(("HTTP " + str(status) + ": " if status else "") + message)
        self.status = status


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
        # directly stops cmd.exe from mangling special characters in keys.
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


def first_line(error):
    lines = [line.strip() for line in str(error).splitlines() if line.strip()]
    return lines[0][:300] if lines else "no details given"


# ------------------------------------------------------------------ HTTP
def ssl_context():
    context = ssl.create_default_context()
    try:
        import certifi  # ships with the Azure CLI's Python
        context.load_verify_locations(certifi.where())
    except Exception:
        pass
    return context


SSL_CONTEXT = ssl_context()
# A deployment or service created seconds ago answers 404 or 503 for a short while, so those are retried.
RETRY_STATUSES = (404, 408, 429, 500, 502, 503, 504)
RETRY_WAIT = 10                          # seconds between tries


def call(method, url, key, body=None, retries=0):
    """One JSON call to Azure OpenAI or Azure AI Search. The key goes in a header and is never printed."""
    data = json.dumps(body).encode("utf-8") if body is not None else None
    request = urllib.request.Request(url, data=data, method=method,
                                     headers={"api-key": key, "Content-Type": "application/json"})
    attempt = 0
    while True:
        try:
            with urllib.request.urlopen(request, timeout=120, context=SSL_CONTEXT) as response:
                text = response.read().decode("utf-8")
                return json.loads(text) if text.strip() else None
        except urllib.error.HTTPError as error:
            failure = HttpError(error.code, error_message(error.read()))
            retry = error.code in RETRY_STATUSES
        except (urllib.error.URLError, OSError) as error:
            failure = HttpError(0, "could not connect (" + str(getattr(error, "reason", error)) + ")")
            retry = True
        if not retry or attempt >= retries:
            raise failure
        attempt += 1
        time.sleep(RETRY_WAIT)


def error_message(raw):
    """Pulls the human-readable message out of an Azure error response."""
    try:
        error = json.loads(raw.decode("utf-8")).get("error") or {}
        return str(error.get("message") or error.get("code") or "no details given")[:500]
    except Exception:
        return "no details given"


# ------------------------------------------------------- knowledge base
def load_articles():
    """Reads every article in knowledge-base/ and checks it is well formed."""
    articles = []
    for path in sorted(KB_FOLDER.glob("*.md")):
        if path.name.lower() == "readme.md":
            continue
        text = path.read_text(encoding="utf-8").replace("\r\n", "\n")
        match = re.match(r"---\n(.*?)\n---\n(.*)", text, re.S)
        if not match:
            stop(path.name + " does not start with the id, title, category and keywords block.")
        fields = {}
        for line in match.group(1).splitlines():
            if ":" in line:
                name, value = line.split(":", 1)
                fields[name.strip()] = value.strip()
        problems = []
        if fields.get("id") != path.stem or not re.fullmatch(r"[A-Za-z0-9_-]+", path.stem):
            problems.append("id must match the file name and use only letters, digits, - and _")
        if not fields.get("title"):
            problems.append("title is missing")
        if fields.get("category") not in CATEGORIES:
            problems.append("category must be one of " + ", ".join(CATEGORIES))
        if not match.group(2).strip():
            problems.append("the article has no text")
        if problems:
            stop(path.name + ": " + "; ".join(problems) + ".")
        articles.append({"id": fields["id"], "title": fields["title"], "category": fields["category"],
                         "keywords": fields.get("keywords", ""), "content": match.group(2).strip()})
    if not articles:
        stop("No articles were found in " + str(KB_FOLDER) + ".")
    return articles


def embed(openai_url, openai_key, texts):
    """Turns each text into a vector with the embedding deployment."""
    response = call("POST", openai_url + "/openai/v1/embeddings", openai_key,
                    {"model": EMBEDDING_DEPLOYMENT, "input": texts}, retries=18)
    rows = sorted(response.get("data") or [], key=lambda row: row.get("index", 0))
    vectors = [row.get("embedding") or [] for row in rows]
    if len(vectors) != len(texts) or not all(vectors):
        raise HttpError(0, "Azure OpenAI did not return an embedding for every text.")
    return vectors


def index_definition(dimensions):
    return {
        "name": SEARCH_INDEX,
        "fields": [
            {"name": "id", "type": "Edm.String", "key": True, "filterable": True},
            {"name": "title", "type": "Edm.String", "searchable": True},
            {"name": "category", "type": "Edm.String", "filterable": True, "facetable": True},
            {"name": "keywords", "type": "Edm.String", "searchable": True},
            {"name": "content", "type": "Edm.String", "searchable": True},
            {"name": "contentVector", "type": "Collection(Edm.Single)", "searchable": True,
             "dimensions": dimensions, "vectorSearchProfile": "kb-vector-profile"},
        ],
        "vectorSearch": {
            "algorithms": [{"name": "kb-hnsw", "kind": "hnsw", "hnswParameters": {"metric": "cosine"}}],
            "profiles": [{"name": "kb-vector-profile", "algorithm": "kb-hnsw"}],
        },
    }


def ensure_index(search_url, admin_key, dimensions):
    """Creates the index, or rebuilds it if the vector size no longer matches the embedding model."""
    index_url = search_url + "/indexes/" + SEARCH_INDEX + "?api-version=" + SEARCH_API
    existing = None
    attempt = 0
    while True:
        try:
            existing = call("GET", index_url, admin_key)
            break
        except HttpError as error:
            if error.status == 404:
                break
            # A search service that was created seconds ago can take a moment to answer.
            if error.status not in (0, 502, 503) or attempt >= 18:
                raise
            attempt += 1
            time.sleep(RETRY_WAIT)
    if existing:
        vector_field = next((f for f in existing.get("fields") or [] if f.get("name") == "contentVector"), {})
        if vector_field.get("dimensions") == dimensions:
            return "kept"
        call("DELETE", index_url, admin_key)
    call("PUT", index_url, admin_key, index_definition(dimensions), retries=3)
    return "rebuilt" if existing else "created"


def upload_articles(search_url, admin_key, articles, vectors):
    """Uploads the articles, then removes any that are in the index but no longer in the folder."""
    docs_url = search_url + "/indexes/" + SEARCH_INDEX + "/docs/index?api-version=" + SEARCH_API
    documents = [dict(article, **{"@search.action": "mergeOrUpload", "contentVector": vector})
                 for article, vector in zip(articles, vectors)]
    result = call("POST", docs_url, admin_key, {"value": documents}, retries=3)
    failed = [row.get("key") for row in (result or {}).get("value") or [] if not row.get("status")]
    if failed:
        raise HttpError(0, "Azure AI Search rejected these articles: " + ", ".join(failed))

    found = call("POST", search_url + "/indexes/" + SEARCH_INDEX + "/docs/search?api-version=" + SEARCH_API,
                 admin_key, {"search": "*", "select": "id", "top": 1000}, retries=3)
    current = {article["id"] for article in articles}
    stale = [row["id"] for row in (found or {}).get("value") or [] if row.get("id") not in current]
    if stale:
        call("POST", docs_url, admin_key,
             {"value": [{"@search.action": "delete", "id": article_id} for article_id in stale]}, retries=3)
    return stale


def search_knowledge_base(search_url, query_key, openai_url, openai_key, text):
    """The same hybrid search the Java API sends: keywords and a vector in one query."""
    body = {"search": re.sub(r"[^\w\s]", " ", text),
            "vectorQueries": [{"kind": "vector", "vector": embed(openai_url, openai_key, [text])[0],
                               "fields": "contentVector", "k": 3}],
            "select": "id,title,category,content", "top": 3}
    url = search_url + "/indexes/" + SEARCH_INDEX + "/docs/search?api-version=" + SEARCH_API
    for _ in range(6):  # new documents take a few seconds to become searchable
        hits = (call("POST", url, query_key, body, retries=3) or {}).get("value") or []
        if hits:
            return hits
        time.sleep(5)
    return []


def triage_test(openai_url, openai_key, reasoning_effort, hits):
    """One chat call in the same shape the Java API sends, so a problem shows up here first."""
    articles = "\n\n".join("[" + hit["id"] + "] " + hit["title"] + "\n" + hit["content"] for hit in hits)
    body = {
        "model": CHAT_DEPLOYMENT,
        "messages": [
            {"role": "system", "content": "You triage IT helpdesk tickets. Choose a category and a priority, and "
                                          "write a short fix based only on the knowledge base articles you are given."},
            {"role": "user", "content": "Ticket title: " + TEST_TICKET[0] + "\nTicket description: " + TEST_TICKET[1]
                                        + "\n\nKnowledge base articles:\n" + articles},
        ],
        "response_format": {"type": "json_schema", "json_schema": {"name": "ticket_triage", "strict": True, "schema": {
            "type": "object",
            "properties": {
                "category": {"type": "string", "enum": CATEGORIES},
                "priority": {"type": "string", "enum": PRIORITIES},
                "suggestedFix": {"type": "string"},
                "articleIds": {"type": "array", "items": {"type": "string"}},
            },
            "required": ["category", "priority", "suggestedFix", "articleIds"],
            "additionalProperties": False,
        }}},
        "max_completion_tokens": 2000,
    }
    if reasoning_effort:
        body["reasoning_effort"] = reasoning_effort
    response = call("POST", openai_url + "/openai/v1/chat/completions", openai_key, body, retries=18)
    content = ((((response or {}).get("choices") or [{}])[0].get("message") or {}).get("content")) or ""
    try:
        answer = json.loads(content)
    except ValueError:
        raise HttpError(0, "the chat model did not answer with JSON")
    if answer.get("category") not in CATEGORIES or answer.get("priority") not in PRIORITIES \
            or not str(answer.get("suggestedFix") or "").strip():
        raise HttpError(0, "the chat model's answer was not in the expected shape")
    return answer


# ------------------------------------------------------------------ Azure
def normalise(name):
    """Quota names and model names spell the same model differently: gpt4.1-mini and gpt-4.1-mini."""
    return re.sub(r"[^a-z0-9]", "", name.lower())


def deployable(location, wanted):
    """Of the wanted (model, version) pairs, returns those with quota here as (model, version, capacity)."""
    prefix = "OpenAI." + DEPLOYMENT_TYPE + "."
    quota = {}
    for entry in az("cognitiveservices", "usage", "list", "-l", location, check=False) or []:
        name = (entry.get("name") or {}).get("value") or ""
        if name.startswith(prefix):
            quota[normalise(name[len(prefix):])] = (entry.get("limit") or 0) - (entry.get("currentValue") or 0)
    catalogue = {}
    for entry in az("cognitiveservices", "model", "list", "-l", location, check=False) or []:
        model = entry.get("model") or {}
        if model.get("format") == "OpenAI" and any(s.get("name") == DEPLOYMENT_TYPE for s in model.get("skus") or []):
            catalogue.setdefault(model.get("name"), []).append(model)

    found = []
    for name, fallback_version in wanted:
        free = quota.get(normalise(name))
        if quota and (free is None or free < 1):
            continue  # no quota for this model on this subscription
        versions = catalogue.get(name) or []
        if catalogue and not versions:
            continue  # not offered in this region
        default = next((m for m in versions if m.get("isDefaultVersion")), None)
        version = (default or {}).get("version") or max((m.get("version") or "" for m in versions), default="") \
            or fallback_version
        found.append((name, version, max(1, min(CAPACITY, int(free))) if free is not None else CAPACITY))
    return found


def search_url_of(service_name):
    return "https://" + service_name + ".search.windows.net"


def openai_url_of(account, name):
    properties = account.get("properties") or {}
    for url in (properties.get("endpoints") or {}).values():
        if isinstance(url, str) and "openai.azure.com" in url:
            return url.rstrip("/")
    return (properties.get("endpoint") or "https://" + name + ".openai.azure.com").rstrip("/")


def create_deployment(group, account_name, deployment, candidates):
    """Tries each candidate model in turn and returns the one that deployed."""
    last_error = "no model with quota was found"
    for name, version, capacity in candidates:
        print("Creating deployment " + deployment + " (" + name + " " + version + ")...")
        try:
            az("cognitiveservices", "account", "deployment", "create", "-g", group, "-n", account_name,
               "--deployment-name", deployment, "--model-name", name, "--model-version", version,
               "--model-format", "OpenAI", "--sku-name", DEPLOYMENT_TYPE, "--sku-capacity", str(capacity))
            return name
        except AzError as error:
            last_error = str(error)
            if "claims" in last_error.lower() or "AADSTS" in last_error:
                raise
            print("  Azure would not deploy " + name + ": " + first_line(error))
    raise AzError(last_error)


def search_keys(subscription_id, group, service_name):
    """Returns (admin key, query key). The API only ever gets the query key, which can read but not change."""
    base = ("https://management.azure.com/subscriptions/" + subscription_id + "/resourceGroups/" + group
            + "/providers/Microsoft.Search/searchServices/" + service_name)
    version = "?api-version=" + ARM_SEARCH_API
    admin = az("rest", "--method", "post", "--url", base + "/listAdminKeys" + version)
    queries = (az("rest", "--method", "post", "--url", base + "/listQueryKeys" + version) or {}).get("value") or []
    if not queries:
        queries = [az("rest", "--method", "post", "--url", base + "/createQueryKey/helpdesk-api" + version)]
    return admin["primaryKey"], queries[0]["key"]


def is_reasoning_model(model_name):
    """The GPT-5 family and the o-series think before answering and take a reasoning_effort setting."""
    return bool(re.match(r"(gpt-5|o\d)", model_name or ""))


def main():
    global AZ
    AZ = find_az()

    print("AI triage: Azure setup")
    print("======================")
    account = az("account", "show", check=False)
    if not account:
        stop("You are not signed in to Azure. Run:  az login   then run this script again.")
    print("Subscription: " + account.get("name", "?"))
    suffix = hashlib.sha1(account["id"].encode("utf-8")).hexdigest()[:6]
    web_app_name = WEB_APP_PREFIX + "-" + suffix
    ai_name = AI_ACCOUNT_PREFIX + "-" + suffix
    articles = load_articles()

    print("Looking at what you already have...")
    app = next((a for a in (az("webapp", "list") or []) if a.get("name") == web_app_name), None)
    if not app:
        stop("The web app " + web_app_name + " does not exist yet. Run scripts/deploy_azure.py first.")
    group = app["resourceGroup"]
    location = region(LOCATION) or region(app.get("location"))
    if not location:
        stop("Could not tell which region the web app is in. Set LOCATION at the top of this script.")

    unregistered = [p for p in PROVIDERS
                    if (az("provider", "show", "-n", p, check=False) or {}).get("registrationState") != "Registered"]
    ai_account = next((a for a in (az("cognitiveservices", "account", "list", "-g", group, check=False) or [])
                       if a.get("name") == ai_name), None)
    deployments = {}
    if ai_account:
        for item in az("cognitiveservices", "account", "deployment", "list", "-g", group, "-n", ai_name) or []:
            deployments[item.get("name")] = ((item.get("properties") or {}).get("model") or {}).get("name") or "?"
    services = az("resource", "list", "--resource-type", "Microsoft.Search/searchServices", check=False) or []
    search = next((s for s in services if s.get("name") == SEARCH_PREFIX + "-" + suffix), None) \
        or next((s for s in services if ((s.get("sku") or {}).get("name") or "").lower() == "free"), None)
    search_name = search["name"] if search else SEARCH_PREFIX + "-" + suffix
    search_group = search["resourceGroup"] if search else group

    chat_candidates = [] if CHAT_DEPLOYMENT in deployments else deployable(location, CHAT_MODELS)
    embedding_candidates = [] if EMBEDDING_DEPLOYMENT in deployments else deployable(location, [EMBEDDING_MODEL])
    if CHAT_DEPLOYMENT not in deployments and not chat_candidates:
        stop("None of the chat models in CHAT_MODELS has quota in " + location + ". Run scripts/check_ai_quota.py "
             "to see which models you can use, then edit CHAT_MODELS at the top of this script.")
    if EMBEDDING_DEPLOYMENT not in deployments and not embedding_candidates:
        stop(EMBEDDING_MODEL[0] + " has no quota in " + location + ". Run scripts/check_ai_quota.py to check.")

    print()
    print("Plan")
    print("----")
    print("Everything goes in resource group " + group + " (" + location + "), next to the web app.")
    for provider in unregistered:
        print("REGISTER  " + provider + " on the subscription. Free, done once.")
    if ai_account:
        print("REUSE     Azure OpenAI resource   " + ai_name)
    else:
        print("CREATE    Azure OpenAI resource   " + ai_name + ". No fixed charge: you pay per use from your credit.")
    for deployment, candidates in ((CHAT_DEPLOYMENT, chat_candidates), (EMBEDDING_DEPLOYMENT, embedding_candidates)):
        if deployment in deployments:
            print("REUSE     deployment " + deployment.ljust(13) + " " + deployments[deployment])
        else:
            others = ", then ".join(name for name, _, _ in candidates[1:])
            print("CREATE    deployment " + deployment.ljust(13) + " " + candidates[0][0] + " " + candidates[0][1]
                  + (" (if Azure refuses it: " + others + ")" if others else ""))
    if search:
        print("REUSE     Azure AI Search service " + search_name)
    else:
        print("CREATE    Azure AI Search service " + search_name + " on the free tier. It never bills.")
    print("LOAD      " + str(len(articles)) + " knowledge base articles into the search index " + SEARCH_INDEX)
    print("TEST      one search and one AI triage, to prove it works")
    print("SET       the AI settings on the web app " + web_app_name + ". The web app restarts.")
    print()
    if input("Type yes to continue: ").strip().lower() != "yes":
        stop("Nothing was changed.")
    print()

    for provider in unregistered:
        print("Registering " + provider + " (this can take a minute or two)...")
        az("provider", "register", "-n", provider, "--wait")

    if ai_account is None:
        print("Creating the Azure OpenAI resource...")
        try:
            az("cognitiveservices", "account", "create", "-g", group, "-n", ai_name, "-l", location,
               "--kind", "AIServices", "--sku", "S0", "--custom-domain", ai_name, "--yes")
        except AzError as error:
            if "claims" in str(error).lower() or "AADSTS" in str(error):
                raise
            print("  Azure would not create a Foundry resource (" + first_line(error) + ").")
            print("  Trying a plain Azure OpenAI resource instead...")
            az("cognitiveservices", "account", "create", "-g", group, "-n", ai_name, "-l", location,
               "--kind", "OpenAI", "--sku", "S0", "--custom-domain", ai_name, "--yes")
    ai_account = az("cognitiveservices", "account", "show", "-g", group, "-n", ai_name)

    chat_model = deployments.get(CHAT_DEPLOYMENT) or create_deployment(group, ai_name, CHAT_DEPLOYMENT, chat_candidates)
    if EMBEDDING_DEPLOYMENT not in deployments:
        create_deployment(group, ai_name, EMBEDDING_DEPLOYMENT, embedding_candidates)

    if search is None:
        print("Creating the Azure AI Search service (this can take a few minutes)...")
        az("search", "service", "create", "-g", group, "-n", search_name, "--sku", "free", "-l", location)
        search = {"name": search_name, "resourceGroup": group}

    openai_url = openai_url_of(ai_account, ai_name)
    openai_key = az("cognitiveservices", "account", "keys", "list", "-g", group, "-n", ai_name)["key1"]
    search_url = search_url_of(search_name)
    admin_key, query_key = search_keys(account["id"], search_group, search_name)
    reasoning_effort = "low" if is_reasoning_model(chat_model) else ""

    try:
        print("Loading the knowledge base (the first call to a new deployment can take a minute)...")
        vectors = embed(openai_url, openai_key,
                        [a["title"] + "\n" + a["keywords"] + "\n" + a["content"] for a in articles])
        index_state = ensure_index(search_url, admin_key, len(vectors[0]))
        removed = upload_articles(search_url, admin_key, articles, vectors)
        print("  Index " + SEARCH_INDEX + " " + index_state + ". " + str(len(articles)) + " articles loaded"
              + (", " + str(len(removed)) + " old ones removed." if removed else "."))

        print("Testing with the ticket: \"" + TEST_TICKET[0] + "\"")
        hits = search_knowledge_base(search_url, query_key, openai_url, openai_key, "\n".join(TEST_TICKET))
        if not hits:
            raise HttpError(0, "the search returned no articles")
        print("  Search found:  " + " | ".join(hit["id"] for hit in hits))
        answer = triage_test(openai_url, openai_key, reasoning_effort, hits)
        print("  AI triage:     " + answer["category"] + ", " + answer["priority"] + ", using "
              + (", ".join(answer.get("articleIds") or []) or "no article"))
    except HttpError as error:
        print()
        print("The Azure resources exist, but a test call failed: " + str(error))
        stop("The web app was not changed. Run the script again in a few minutes. If it fails the same way, "
             "the message above says what Azure objected to.")

    print("Saving the AI settings on the web app...")
    settings = {
        "AZURE_OPENAI_ENDPOINT": openai_url,
        "AZURE_OPENAI_API_KEY": openai_key,
        "AZURE_OPENAI_CHAT_DEPLOYMENT": CHAT_DEPLOYMENT,
        "AZURE_OPENAI_EMBEDDING_DEPLOYMENT": EMBEDDING_DEPLOYMENT,
        "AZURE_SEARCH_ENDPOINT": search_url,
        "AZURE_SEARCH_API_KEY": query_key,
        "AZURE_SEARCH_INDEX": SEARCH_INDEX,
    }
    if reasoning_effort:
        settings["AZURE_OPENAI_REASONING_EFFORT"] = reasoning_effort
    else:
        az("webapp", "config", "appsettings", "delete", "-g", group, "-n", web_app_name,
           "--setting-names", "AZURE_OPENAI_REASONING_EFFORT", check=False, parse=False)
    # The output would echo the keys, so it is thrown away.
    az("webapp", "config", "appsettings", "set", "-g", group, "-n", web_app_name,
       "--settings", *[name + "=" + value for name, value in settings.items()], parse=False)

    url = "https://" + (app.get("defaultHostName") or web_app_name + ".azurewebsites.net")
    print()
    print("Done. AI triage is ready on Azure (chat model: " + chat_model + ").")
    print()
    print("Next: commit and push. The pipeline deploys the new API code.")
    print("When the Deploy stage is green, open " + url + "/swagger-ui.html")
    print("  1. Authorize with your API key.")
    print("  2. POST /api/tickets to raise a ticket, and note its id.")
    print("  3. POST /api/tickets/{id}/auto-triage. The answer has the category, priority, suggestedFix and kbArticles.")
    print("The keys are in the Azure portal: the web app > Environment variables. They are never written to the repo.")


if __name__ == "__main__":
    try:
        main()
    except AzError as error:
        print()
        print(str(error))
        if "claims" in str(error).lower() or "AADSTS50076" in str(error):
            stop("Azure wants a fresh sign-in with MFA before it allows changes. Run  az logout  then run the "
                 "'az login ...' line shown above exactly as printed, then run this script again.")
        stop("An Azure command failed. Fix the problem above and run the script again. Finished steps are skipped.")
    except KeyboardInterrupt:
        stop("Cancelled.")
