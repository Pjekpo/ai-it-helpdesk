# Builds the Power Platform custom connector file for the ticket API from the API's own OpenAPI document. Run: python scripts/build_connector.py
#
# Power Platform custom connectors only accept OpenAPI 2.0. The API publishes OpenAPI 3.1, so this script converts it.
# Run it again whenever the API's endpoints change, then update the connector in Power Automate.
# To build from an API running on your own machine:  python scripts/build_connector.py http://localhost:8080/v3/api-docs

import json
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

# ----------------------------------------------------------------- settings
API_URL = "https://uf-helpdesk-api-1fe090.azurewebsites.net"   # the address the connector calls
CONNECTOR_TITLE = "Upward Forge Helpdesk"
OUTPUT_FILE = "microsoft-365/helpdesk-connector.swagger.json"
# Names shown in Power Automate and Power Apps for the API's short parameter names.
FRIENDLY_NAMES = {"id": "Ticket id", "q": "Search text", "page": "Page number", "size": "Page size",
                  "limit": "Maximum results", "kbArticles": "Knowledge base articles"}
# ---------------------------------------------------------------------------

REPO_ROOT = Path(__file__).resolve().parent.parent
METHODS = ("get", "post", "put", "patch", "delete")
MAX_SUMMARY = 80          # Power Automate shows the summary as the action name
MAX_FILE_BYTES = 1_000_000  # Power Platform's limit for a connector definition
SCHEMA_KEYS = ("type", "format", "enum", "default", "description", "minimum", "maximum", "maxLength", "required")
KNOWN_FORMATS = {"int32", "int64", "float", "double", "date", "date-time"}   # other formats are only hints, so they are dropped
OPENAPI_3_ONLY = {"requestBody", "content", "components", "servers", "oneOf", "anyOf", "allOf", "nullable"}
PROBLEM = {
    "type": "object",
    "description": "The error format of the API (RFC 9457 problem JSON).",
    "properties": {
        "title": {"type": "string", "x-ms-summary": "Error title"},
        "status": {"type": "integer", "format": "int32", "x-ms-summary": "Status code"},
        "detail": {"type": "string", "x-ms-summary": "Error detail"},
    },
}


def stop(message):
    print()
    print("STOPPED: " + message)
    sys.exit(1)


def load_document(source):
    """Reads the OpenAPI document from a web address or a file."""
    if re.match(r"https?://", source):
        try:
            with urllib.request.urlopen(source, timeout=90) as response:
                return json.loads(response.read().decode("utf-8"))
        except (urllib.error.URLError, OSError, ValueError) as error:
            stop("Could not read " + source + " (" + str(getattr(error, "reason", error)) + "). "
                 "If the API is on the free plan it may be waking up. Wait a minute and run this again.")
    try:
        return json.loads(Path(source).read_text(encoding="utf-8"))
    except (OSError, ValueError) as error:
        stop("Could not read " + source + " (" + str(error) + ").")


def friendly(name):
    """requesterEmail becomes 'Requester email'."""
    if name in FRIENDLY_NAMES:
        return FRIENDLY_NAMES[name]
    words = re.sub(r"(?<=[a-z0-9])(?=[A-Z])", " ", name).replace("_", " ").replace("-", " ")
    return words[:1].upper() + words[1:].lower()


def convert_schema(schema):
    """Rewrites one OpenAPI 3.1 schema as OpenAPI 2.0."""
    if "$ref" in schema:
        return {"$ref": schema["$ref"].replace("#/components/schemas/", "#/definitions/")}
    converted = {key: schema[key] for key in SCHEMA_KEYS if key in schema}
    if converted.get("format") not in KNOWN_FORMATS:
        converted.pop("format", None)
    if isinstance(converted.get("type"), list):
        # 3.1 writes "text or nothing" as ["string", "null"]. 2.0 has one type and a separate flag.
        kinds = [kind for kind in converted["type"] if kind != "null"]
        converted["type"] = kinds[0] if kinds else "string"
        converted["x-nullable"] = True
    if "items" in schema:
        converted["items"] = convert_schema(schema["items"])
    if "properties" in schema:
        converted["properties"] = {}
        for name, value in schema["properties"].items():
            converted["properties"][name] = convert_schema(value)
            if "$ref" not in converted["properties"][name]:
                converted["properties"][name]["x-ms-summary"] = friendly(name)
    return converted


def convert_parameter(parameter):
    """A path or query parameter. In 2.0 its type sits on the parameter itself, not in a schema."""
    converted = {"name": parameter["name"], "in": parameter["in"], "required": bool(parameter.get("required")),
                 "x-ms-summary": friendly(parameter["name"])}
    converted.update(convert_schema(parameter.get("schema") or {"type": "string"}))
    if parameter.get("description"):
        converted["description"] = parameter["description"]
    if parameter["in"] == "path":
        converted["x-ms-url-encoding"] = "single"
    elif not converted["required"]:
        converted["x-ms-visibility"] = "advanced"
    return converted


def first_schema(content):
    """The schema of a request or response body, whichever media type it is listed under."""
    for media_type in ("application/json", "*/*"):
        if media_type in (content or {}):
            return (content[media_type] or {}).get("schema")
    return None


def convert_operation(operation):
    text = (operation.get("summary") or operation["operationId"]).strip()
    summary = text.split(". ")[0].rstrip(".")
    converted = {"operationId": operation["operationId"], "summary": summary,
                 "description": operation.get("description") or text,
                 "parameters": [convert_parameter(p) for p in operation.get("parameters") or []], "responses": {}}
    body = first_schema((operation.get("requestBody") or {}).get("content"))
    if body:
        converted["parameters"].append({"name": "body", "in": "body", "required": True,
                                        "schema": convert_schema(body)})
    for status, response in (operation.get("responses") or {}).items():
        entry = {"description": response.get("description") or "OK"}
        schema = first_schema(response.get("content"))
        if schema:
            entry["schema"] = convert_schema(schema)
        converted["responses"][str(status)] = entry
    converted["responses"]["default"] = {"description": "An error. The body says what went wrong.",
                                         "schema": {"$ref": "#/definitions/Problem"}}
    return converted


def build(document, api_url):
    info = document.get("info") or {}
    scheme, host = api_url.rstrip("/").split("://", 1)
    connector = {
        "swagger": "2.0",
        "info": {"title": CONNECTOR_TITLE, "description": info.get("description") or CONNECTOR_TITLE,
                 "version": str(info.get("version") or "1.0")},
        "host": host,
        "basePath": "/",
        "schemes": [scheme],
        "consumes": ["application/json"],
        "produces": ["application/json"],
        "paths": {},
        "definitions": {"Problem": PROBLEM},
    }
    for path in sorted(document.get("paths") or {}):
        for method in METHODS:
            operation = document["paths"][path].get(method)
            if operation:
                connector["paths"].setdefault(path, {})[method] = convert_operation(operation)
    for name in sorted((document.get("components") or {}).get("schemas") or {}):
        connector["definitions"][name] = convert_schema(document["components"]["schemas"][name])

    key = next((s for s in ((document.get("components") or {}).get("securitySchemes") or {}).values()
                if s.get("type") == "apiKey" and s.get("in") == "header"), None)
    if not key:
        stop("The API's OpenAPI document does not describe its API key header, so the connector would have no sign-in.")
    connector["securityDefinitions"] = {"apiKey": {"type": "apiKey", "in": "header", "name": key["name"]}}
    connector["security"] = [{"apiKey": []}]
    return connector


def keywords_in(node):
    """Every keyword used in the file. The names of an object's own properties are data, not keywords."""
    found = set()
    if isinstance(node, dict):
        for key, value in node.items():
            found.add(key)
            for child in (value.values() if key == "properties" and isinstance(value, dict) else [value]):
                found |= keywords_in(child)
    elif isinstance(node, list):
        for item in node:
            found |= keywords_in(item)
    return found


def problems_in(connector, text):
    """Checks the finished file against the rules Power Platform applies when it imports a connector."""
    problems = []
    if len(text.encode("utf-8")) >= MAX_FILE_BYTES:
        problems.append("the file is 1 MB or more")
    if "/" in connector["host"] or connector["schemes"] != ["https"]:
        problems.append("the address must be an https host name with no path: " + connector["host"])
    if "#/components/" in text:
        problems.append("a reference still points at #/components/, which OpenAPI 2.0 does not have")
    for leftover in sorted(keywords_in(connector) & OPENAPI_3_ONLY):
        problems.append("OpenAPI 3 wording is still in the file: " + leftover)
    for reference in set(re.findall(r'"\$ref": "#/definitions/([^"]+)"', text)):
        if reference not in connector["definitions"]:
            problems.append("a reference points at a definition that is missing: " + reference)
    seen = set()
    for path, methods in connector["paths"].items():
        for method, operation in methods.items():
            where = method.upper() + " " + path
            if operation["operationId"] in seen:
                problems.append("operationId is used twice: " + operation["operationId"])
            seen.add(operation["operationId"])
            if not operation["summary"] or len(operation["summary"]) > MAX_SUMMARY:
                problems.append(where + ": the summary must be 1 to " + str(MAX_SUMMARY) + " characters")
            if not any(status.startswith("2") for status in operation["responses"]):
                problems.append(where + ": no success response is described")
            declared = {p["name"] for p in operation["parameters"] if p["in"] == "path"}
            if declared != set(re.findall(r"{([^}]+)}", path)):
                problems.append(where + ": the path parameters do not match the address")
            if sum(1 for p in operation["parameters"] if p["in"] == "body") > 1:
                problems.append(where + ": more than one body")
    if not seen:
        problems.append("the API document has no operations")
    return problems


def main():
    source = sys.argv[1] if len(sys.argv) > 1 else API_URL.rstrip("/") + "/v3/api-docs"
    print("Reading " + source)
    connector = build(load_document(source), API_URL)
    text = json.dumps(connector, indent=2) + "\n"
    problems = problems_in(connector, text)
    if problems:
        stop("The connector file was not written:\n  - " + "\n  - ".join(problems))

    output = REPO_ROOT / OUTPUT_FILE
    output.parent.mkdir(parents=True, exist_ok=True)
    unchanged = output.exists() and output.read_text(encoding="utf-8") == text
    with open(output, "w", encoding="utf-8", newline="\n") as handle:
        handle.write(text)

    print("Connector calls: " + API_URL)
    print("Sign-in: API key in the " + connector["securityDefinitions"]["apiKey"]["name"] + " header")
    print("Actions:")
    for path, methods in connector["paths"].items():
        for method, operation in methods.items():
            print("  " + operation["operationId"].ljust(22) + operation["summary"])
    print()
    print(OUTPUT_FILE + (" is already up to date." if unchanged else " written."))


if __name__ == "__main__":
    main()
