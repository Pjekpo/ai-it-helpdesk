# Helpdesk MCP server

An MCP server that lets an AI assistant work the Upward Forge helpdesk: it calls the live ticket API with five tools.

| Tool | What it does |
|---|---|
| `create_ticket` | Raises a ticket, then asks the API to triage it with AI (category, priority, suggested fix) |
| `search_tickets` | Finds tickets by text, status, priority or category |
| `get_ticket` | Reads one ticket with its SLA deadlines |
| `resolve_ticket` | Closes a ticket with resolution notes |
| `search_knowledge_base` | Looks up fix articles for a problem |

## Settings

| Variable | Needed | Meaning |
|---|---|---|
| `HELPDESK_API_KEY` | yes | The API key for the helpdesk API. It is sent as `X-API-Key` and never printed |
| `HELPDESK_API_URL` | no | Defaults to the live API |

## Run the tests

```
pip install -r mcp-server/requirements.txt
python -m pytest mcp-server/tests
```

The tests use a fake API, so they need no key and make no network calls.

## Add it to Claude Desktop

In `claude_desktop_config.json`, under `mcpServers`, with the key typed in by you:

```json
"upward-forge-helpdesk": {
  "command": "python",
  "args": ["C:\\path\\to\\ai-it-helpdesk\\mcp-server\\server.py"],
  "env": { "HELPDESK_API_KEY": "paste-your-key-here" }
}
```

That file stays on your computer. Do not commit it.
