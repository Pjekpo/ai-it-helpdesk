# Tests for the MCP server using a fake helpdesk API. Run: python -m pytest mcp-server/tests
import json
import sys
from pathlib import Path

import httpx
import pytest
from mcp import Client

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import server  # noqa: E402

TICKET = {"id": 7, "title": "Outlook down", "status": "OPEN", "category": "EMAIL", "priority": "HIGH"}


def data(result):
    """The JSON a tool returned, read from its text content."""
    return json.loads(result.content[0].text)


class FakeApi:
    """Records every request and answers from a small table."""

    def __init__(self):
        self.requests: list[httpx.Request] = []
        self.status_override: int | None = None

    def handler(self, request: httpx.Request) -> httpx.Response:
        self.requests.append(request)
        if self.status_override:
            return httpx.Response(self.status_override, json={"title": "Bad", "detail": "It went wrong"})
        path = request.url.path
        if request.method == "POST" and path == "/api/tickets":
            return httpx.Response(201, json={**TICKET, "category": "OTHER", "priority": "MEDIUM"})
        if path.endswith("/auto-triage"):
            return httpx.Response(200, json=TICKET)
        if path.endswith("/resolve"):
            return httpx.Response(200, json={**TICKET, "status": "RESOLVED"})
        if path == "/api/tickets":
            return httpx.Response(200, json={"items": [TICKET], "page": 0, "size": 20, "totalItems": 1, "totalPages": 1})
        if path == "/api/kb/search":
            return httpx.Response(200, json=[{"id": "vpn-cannot-connect", "title": "VPN", "category": "NETWORK_VPN", "content": "x"}])
        if path.startswith("/api/tickets/"):
            return httpx.Response(200, json=TICKET)
        return httpx.Response(404, json={"detail": "nope"})


@pytest.fixture
def anyio_backend():
    return "asyncio"


@pytest.fixture
def fake():
    return FakeApi()


@pytest.fixture
async def client(fake):
    http = httpx.Client(base_url="http://fake", transport=httpx.MockTransport(fake.handler))
    async with Client(server.create_server(server.HelpdeskApi(http)), raise_exceptions=True) as c:
        yield c


@pytest.mark.anyio
async def test_the_five_tools_are_offered(client):
    tools = await client.list_tools()
    assert {t.name for t in tools.tools} == {"create_ticket", "search_tickets", "get_ticket", "resolve_ticket",
                                              "search_knowledge_base"}


@pytest.mark.anyio
async def test_create_ticket_posts_camel_case_body_then_auto_triages(client, fake):
    result = await client.call_tool("create_ticket", {
        "title": "Outlook down", "description": "Cannot send", "requester_name": "Sam",
        "requester_email": "sam@example.com", "priority": "high"})
    assert result.is_error is False
    assert data(result)["category"] == "EMAIL"
    post, triage = fake.requests
    assert json.loads(post.content) == {"title": "Outlook down", "description": "Cannot send",
                                        "requesterName": "Sam", "requesterEmail": "sam@example.com",
                                        "priority": "HIGH"}
    assert triage.url.path == "/api/tickets/7/auto-triage"


@pytest.mark.anyio
async def test_create_ticket_without_auto_triage_makes_one_call(client, fake):
    await client.call_tool("create_ticket", {"title": "t", "description": "d", "requester_name": "n",
                                             "requester_email": "a@b.co", "auto_triage": False})
    assert len(fake.requests) == 1
    assert "priority" not in json.loads(fake.requests[0].content)


@pytest.mark.anyio
async def test_bad_priority_is_refused_before_any_request(client, fake):
    result = await client.call_tool("create_ticket", {"title": "t", "description": "d", "requester_name": "n",
                                                      "requester_email": "a@b.co", "priority": "PANIC"})
    assert result.is_error is True
    assert fake.requests == []


@pytest.mark.anyio
async def test_search_tickets_sends_filters_as_query_parameters(client, fake):
    result = await client.call_tool("search_tickets", {"query": "outlook", "status": "open", "size": 500})
    assert data(result)["totalItems"] == 1
    params = dict(fake.requests[0].url.params)
    assert params == {"page": "0", "size": "100", "status": "OPEN", "q": "outlook"}


@pytest.mark.anyio
async def test_search_tickets_refuses_an_unknown_status(client, fake):
    result = await client.call_tool("search_tickets", {"status": "DONE"})
    assert result.is_error is True and fake.requests == []


@pytest.mark.anyio
async def test_get_ticket_uses_the_ticket_number_in_the_path(client, fake):
    await client.call_tool("get_ticket", {"ticket_id": 7})
    assert fake.requests[0].url.path == "/api/tickets/7"


@pytest.mark.anyio
async def test_resolve_ticket_sends_the_notes(client, fake):
    result = await client.call_tool("resolve_ticket", {"ticket_id": 7, "resolution_notes": "Cleared cache"})
    assert data(result)["status"] == "RESOLVED"
    assert json.loads(fake.requests[0].content) == {"resolutionNotes": "Cleared cache"}


@pytest.mark.anyio
async def test_resolve_ticket_refuses_blank_notes(client, fake):
    result = await client.call_tool("resolve_ticket", {"ticket_id": 7, "resolution_notes": "   "})
    assert result.is_error is True and fake.requests == []


@pytest.mark.anyio
async def test_knowledge_base_search_passes_query_and_limit(client, fake):
    await client.call_tool("search_knowledge_base", {"query": "vpn", "limit": 99})
    assert dict(fake.requests[0].url.params) == {"q": "vpn", "limit": "10"}


@pytest.mark.anyio
async def test_api_errors_reach_the_model_as_tool_errors_with_the_detail(client, fake):
    fake.status_override = 404
    result = await client.call_tool("get_ticket", {"ticket_id": 99})
    assert result.is_error is True
    assert "404" in result.content[0].text and "It went wrong" in result.content[0].text


@pytest.mark.anyio
async def test_a_401_names_the_key_setting_without_showing_a_key(client, fake):
    fake.status_override = 401
    result = await client.call_tool("get_ticket", {"ticket_id": 1})
    assert result.is_error is True and "HELPDESK_API_KEY" in result.content[0].text


def test_the_real_client_sends_the_key_header_and_never_logs_it(monkeypatch, capsys):
    seen = {}

    def handler(request):
        seen["key"] = request.headers.get("X-API-Key")
        return httpx.Response(200, json={})

    http = httpx.Client(base_url="http://fake", headers={"X-API-Key": "secret-value"},
                        transport=httpx.MockTransport(handler))
    server.HelpdeskApi(http).call("GET", "/api/tickets/1")
    assert seen["key"] == "secret-value"
    assert "secret-value" not in capsys.readouterr().out


def test_main_stops_without_a_key(monkeypatch):
    monkeypatch.delenv("HELPDESK_API_KEY", raising=False)
    with pytest.raises(SystemExit) as stop:
        server.main()
    assert "HELPDESK_API_KEY" in str(stop.value)
