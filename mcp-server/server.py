# MCP server for the Upward Forge helpdesk API. Run: HELPDESK_API_KEY=... python mcp-server/server.py
# Settings come from environment variables: HELPDESK_API_URL (optional) and HELPDESK_API_KEY (required). The key is never printed.
import os
import sys

import httpx
from mcp.server.mcpserver import MCPServer
from mcp.server.mcpserver.exceptions import ToolError

DEFAULT_URL = "https://uf-helpdesk-api-1fe090.azurewebsites.net"
STATUSES = {"OPEN", "IN_PROGRESS", "RESOLVED"}
PRIORITIES = {"LOW", "MEDIUM", "HIGH", "URGENT"}
CATEGORIES = {"ACCOUNT_ACCESS", "EMAIL", "NETWORK_VPN", "PRINTING", "HARDWARE", "SOFTWARE", "OTHER"}


class HelpdeskApi:
    """Thin client for the ticket API. Turns HTTP errors into messages the model can read."""

    def __init__(self, http: httpx.Client):
        self.http = http

    def call(self, method: str, path: str, **kwargs):
        try:
            response = self.http.request(method, path, **kwargs)
        except httpx.HTTPError as error:
            raise ToolError(f"Could not reach the helpdesk API: {type(error).__name__}") from error
        if response.status_code == 401:
            raise ToolError("The helpdesk API rejected the API key (HTTP 401). Check HELPDESK_API_KEY.")
        if response.is_error:
            try:
                body = response.json()
                detail = body.get("detail") or body.get("title") or ""
            except ValueError:
                detail = ""
            raise ToolError(f"Helpdesk API error {response.status_code}: {detail}".strip())
        return response.json()


def create_server(api: HelpdeskApi) -> MCPServer:
    mcp = MCPServer("upward-forge-helpdesk", instructions=(
        "Tools for the Upward Forge IT helpdesk. Search the knowledge base before raising a ticket, "
        "and search tickets before resolving one."))

    @mcp.tool()
    def create_ticket(title: str, description: str, requester_name: str, requester_email: str,
                      priority: str | None = None, auto_triage: bool = True) -> dict:
        """Create a helpdesk ticket. Priority is optional (LOW, MEDIUM, HIGH, URGENT). With auto_triage the
        AI sets the category, priority and a suggested fix from the knowledge base."""
        body = {"title": title, "description": description, "requesterName": requester_name,
                "requesterEmail": requester_email}
        if priority:
            priority = priority.upper()
            if priority not in PRIORITIES:
                raise ToolError(f"priority must be one of {sorted(PRIORITIES)}")
            body["priority"] = priority
        ticket = api.call("POST", "/api/tickets", json=body)
        if auto_triage:
            ticket = api.call("POST", f"/api/tickets/{ticket['id']}/auto-triage")
        return ticket

    @mcp.tool()
    def search_tickets(query: str | None = None, status: str | None = None, priority: str | None = None,
                       category: str | None = None, page: int = 0, size: int = 20) -> dict:
        """Search tickets by free text and filters. Status: OPEN, IN_PROGRESS, RESOLVED. Returns one page."""
        params: dict = {"page": max(page, 0), "size": min(max(size, 1), 100)}
        for name, value, allowed in (("status", status, STATUSES), ("priority", priority, PRIORITIES),
                                     ("category", category, CATEGORIES)):
            if value:
                if value.upper() not in allowed:
                    raise ToolError(f"{name} must be one of {sorted(allowed)}")
                params[name] = value.upper()
        if query:
            params["q"] = query
        return api.call("GET", "/api/tickets", params=params)

    @mcp.tool()
    def get_ticket(ticket_id: int) -> dict:
        """Get one ticket by its number, including SLA deadlines and any suggested fix."""
        return api.call("GET", f"/api/tickets/{ticket_id}")

    @mcp.tool()
    def resolve_ticket(ticket_id: int, resolution_notes: str) -> dict:
        """Mark a ticket resolved. The notes say what fixed it (up to 4000 characters)."""
        if not resolution_notes.strip():
            raise ToolError("resolution_notes cannot be empty")
        return api.call("POST", f"/api/tickets/{ticket_id}/resolve", json={"resolutionNotes": resolution_notes})

    @mcp.tool()
    def search_knowledge_base(query: str, limit: int = 3) -> list:
        """Search the IT knowledge base for fix articles that match a problem description."""
        return api.call("GET", "/api/kb/search", params={"q": query, "limit": min(max(limit, 1), 10)})

    return mcp


def main() -> None:
    key = os.environ.get("HELPDESK_API_KEY", "")
    if not key:
        sys.exit("Set the HELPDESK_API_KEY environment variable first.")
    url = os.environ.get("HELPDESK_API_URL", DEFAULT_URL).rstrip("/")
    http = httpx.Client(base_url=url, headers={"X-API-Key": key}, timeout=30.0)
    create_server(HelpdeskApi(http)).run(transport="stdio")


if __name__ == "__main__":
    main()
