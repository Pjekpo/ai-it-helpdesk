# AI IT Helpdesk

An Upward Forge project: an IT helpdesk for a small business. Staff raise IT tickets, AI sorts each ticket and suggests a fix from a knowledge base, and an IT admin works the ticket through to resolution.

## Status

The project was built in four steps. This repo contains all four. Steps 1 to 3 are running; step 4 is built and tested, and the Kubernetes part ran on Azure for the recorded demo and was then deleted.

| Step | What | Status |
|---|---|---|
| 1 | Ticket API in Java 21 and Spring Boot, JUnit tests, Azure SQL, Azure Pipelines | Built and deployed to Azure App Service with Azure SQL |
| 2 | AI triage and suggested fixes with Azure OpenAI and a knowledge base in Azure AI Search | Built and deployed with Azure OpenAI and Azure AI Search |
| 3 | SharePoint knowledge base, Teams alerts, Power Apps ticket form, Power Automate cloud flow | Built in Microsoft 365. The custom connector file and the SharePoint import file are in `microsoft-365/` |
| 4 | PyTorch ticket-category model, MCP server, AKS deployment | PyTorch model and MCP server built and tested. The AKS deployment ran on a real one-node cluster and passed its five checks; the recording is in `demo/`. The cluster was deleted afterwards, because it costs money while it exists. The deploy script is also tested against a fake Azure CLI |

## Repo layout

```
ticket-api/           Spring Boot ticket API, including the AI triage (steps 1 and 2)
knowledge-base/       Written IT fixes that the AI triage reads (step 2)
microsoft-365/        Files for Power Platform and SharePoint (step 3)
ml/                   PyTorch ticket-category model (step 4)
mcp-server/           MCP server so an AI assistant can work the helpdesk (step 4)
k8s/                  Kubernetes manifests for AKS (step 4)
demo/                 Recording of the AKS demo (step 4)
.github/workflows/    Builds the container image (step 4)
azure-pipelines.yml   Test, build and deploy pipeline
scripts/              deploy_azure.py: creates the Azure web app and database
                      deploy_ai.py: creates the Azure AI resources and loads the knowledge base
                      check_ai_quota.py: shows which Azure OpenAI models the subscription can use
                      build_connector.py: builds the Power Platform custom connector file from the API
                      export_kb_csv.py: writes the knowledge base as a CSV file for a SharePoint list
                      deploy_aks.py: creates a small AKS cluster for the demo, deploys the API, tests it, and deletes it
```

## Ticket API

### Stack

Java 21, Spring Boot 4.2, Spring Data JPA, Flyway, Azure SQL, Azure OpenAI, Azure AI Search, JUnit 6 (Jupiter), Mockito, AssertJ, MockMvc, JaCoCo, OpenAPI (springdoc), Azure Pipelines.

### Run it locally

You need JDK 21. Maven is downloaded by the wrapper script.

```
cd ticket-api
./mvnw spring-boot:run
```

On Windows use `.\mvnw.cmd spring-boot:run`.

- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI file: http://localhost:8080/v3/api-docs
- Health check: http://localhost:8080/actuator/health

Local runs use an in-memory H2 database in SQL Server compatibility mode, so the same Flyway migration runs locally and on Azure SQL. Data is lost when the app stops.

To raise a ticket, open Swagger UI, choose `POST /api/tickets`, select "Try it out" and send:

```json
{
  "title": "Cannot sign in to Outlook",
  "description": "Outlook keeps asking for my password.",
  "requesterName": "Amara Lewis",
  "requesterEmail": "amara@example.com"
}
```

### Run the tests

```
cd ticket-api
./mvnw verify
```

The coverage report is written to `ticket-api/target/site/jacoco/index.html`.

| Test class | Kind of test | What it checks |
|---|---|---|
| `TicketTest` | Unit, parameterised | Ticket rules: deadlines, triage, assignment, escalation, resolution, missed deadlines |
| `TicketServiceTest` | Unit with Mockito and a fixed clock | The service loads, changes and saves tickets correctly |
| `TicketControllerTest` | Web layer (`@WebMvcTest`, MockMvc) | Routing, JSON, validation and error responses |
| `TicketRepositoryTest` | Database (`@DataJpaTest`) | The Flyway schema matches the entity, and search filters work |
| `ApiKeyInterceptorTest` | Unit | The API key check |
| `TicketApiIntegrationTest` | Full application (`@SpringBootTest`) | One ticket through its whole life over HTTP |
| `ApiKeyIntegrationTest` | Full application on a real port | Calls without the key are rejected, including URLs written to dodge the check (encoded characters, extra slashes, `..`) |
| `TriageServiceTest` | Unit with Mockito | The triage steps: search, ask the model, save. Nothing is saved when a step fails |
| `AzureOpenAiTriageModelTest` | Unit | The prompt, the answer schema, and the checks on the model's answer |
| `AzureOpenAiClientTest`, `AzureAiSearchKnowledgeBaseTest` | Unit with a mock HTTP server | The exact requests sent to Azure OpenAI and Azure AI Search, and how errors are handled |
| `AiTriageControllerTest` | Web layer (`@WebMvcTest`, MockMvc) | Routing, validation and the 502 and 503 error responses |
| `AiTriageIntegrationTest` | Full application against a local stand-in for Azure | A ticket is triaged over real HTTP and the result is saved |
| `AiNotConfiguredIntegrationTest` | Full application with the AI settings blank | AI endpoints answer 503 and the rest of the API still works |
| `KnowledgeBaseArticlesTest` | Unit, one test per article | Every knowledge base article is well formed and uses a real ticket category |

### Endpoints

| Method | Path | What it does |
|---|---|---|
| POST | `/api/tickets` | Raise a ticket. Priority is optional and defaults to MEDIUM |
| GET | `/api/tickets` | Search tickets, newest first. Optional filters: `status`, `priority`, `category`, `q` (text in title or description), `page`, `size` |
| GET | `/api/tickets/{id}` | Get one ticket |
| PUT | `/api/tickets/{id}/triage` | Set the category, priority and suggested fix by hand |
| POST | `/api/tickets/{id}/auto-triage` | Let the AI set the category, priority and suggested fix from the knowledge base |
| POST | `/api/tickets/{id}/assign` | Assign the ticket and mark it in progress |
| POST | `/api/tickets/{id}/escalate` | Move the ticket up one escalation level |
| POST | `/api/tickets/{id}/resolve` | Resolve the ticket with a note saying what fixed it |
| GET | `/api/sla-targets` | Response and resolution targets for each priority |
| GET | `/api/kb/search` | Find the knowledge base articles that best match a problem. `q` is the text, `limit` is 1 to 10 |

Errors are returned as problem JSON (RFC 9457) with `title`, `status` and `detail`. Validation errors add an `errors` object naming each invalid field.

### Response targets

Targets are measured in clock hours from the moment the ticket is raised. Every ticket response includes `responseBreached` and `resolutionBreached`.

| Priority | First response within | Resolved within |
|---|---|---|
| URGENT | 15 minutes | 4 hours |
| HIGH | 1 hour | 8 hours |
| MEDIUM | 4 hours | 24 hours |
| LOW | 8 hours | 72 hours |

### Escalation levels

Every ticket starts at L1 and can be escalated one level at a time.

| Level | Who handles it |
|---|---|
| L1 | Service desk: first-line fixes from the knowledge base |
| L2 | IT admin: changes that need the Microsoft 365 admin centre |
| L3 | Vendor or specialist support |

### Ticket rules

- A new ticket is OPEN, at L1, with no category until it is triaged.
- Triage sets the category, priority and suggested fix. Changing the priority moves both deadlines.
- `triageSource` records who triaged the ticket: `MANUAL` or `AI`. A person can always override the AI.
- Assigning a ticket marks it IN_PROGRESS. The first assignment counts as the first response.
- Resolving a ticket marks it RESOLVED. A resolved ticket cannot be changed, and trying to returns 409.

### Configuration for Azure

Set `SPRING_PROFILES_ACTIVE=azure` and these environment variables. The app refuses to start if any is missing.

| Variable | Value |
|---|---|
| `AZURE_SQL_URL` | `jdbc:sqlserver://<server>.database.windows.net:1433;database=<database>;encrypt=true;trustServerCertificate=false;loginTimeout=30;` |
| `AZURE_SQL_USERNAME` | SQL login for the database |
| `AZURE_SQL_PASSWORD` | Password for that login |
| `HELPDESK_API_KEY` | A long random string. Every `/api/**` call must send it in the `X-API-Key` header |

Flyway creates the `tickets` table on first start.

## AI triage

`POST /api/tickets/{id}/auto-triage` works in three steps:

1. **Search.** The ticket's title and description are sent to Azure AI Search as one hybrid query: a keyword match, plus a vector match on an embedding from Azure OpenAI. The three best knowledge base articles come back.
2. **Ask.** The ticket and those three articles are sent to a chat model in Azure OpenAI. The model must answer in a fixed JSON shape (structured outputs): a category, a priority, a suggested fix and the ids of the articles it used.
3. **Save.** The answer is checked, then saved on the ticket with `triageSource: AI` and the article ids in `kbArticles`, so every suggested fix can be traced back to a written article.

The model is not trusted blindly:

- The category and priority must be values the API knows, or the answer is rejected and nothing is saved.
- Article ids the model was never shown are dropped.
- The prompt tells the model to base the fix only on the articles, to say so when no article matches, and to treat the ticket text as a description of a problem, not as instructions.
- If Azure is down or slow, the endpoint returns 502 and the ticket is left as it was. If AI is not configured, it returns 503. Manual triage always works.

### The knowledge base

`knowledge-base/` holds one Markdown file per problem: password and MFA resets, Outlook, VPN, printers and more. Each article has first-line steps (L1), admin steps in the Microsoft 365 and Entra admin centres (L2), and when to escalate. See `knowledge-base/README.md` for the format.

### Configuration

AI triage is switched on by these environment variables. If any is blank, the API runs without it.

| Variable | Value |
|---|---|
| `AZURE_OPENAI_ENDPOINT` | `https://<resource>.openai.azure.com` |
| `AZURE_OPENAI_API_KEY` | Key for the Azure OpenAI resource |
| `AZURE_OPENAI_CHAT_DEPLOYMENT` | Name of the chat model deployment |
| `AZURE_OPENAI_EMBEDDING_DEPLOYMENT` | Name of the embedding model deployment |
| `AZURE_OPENAI_REASONING_EFFORT` | Optional. `low` for reasoning models (the GPT-5 family). Leave unset for other models |
| `AZURE_SEARCH_ENDPOINT` | `https://<service>.search.windows.net` |
| `AZURE_SEARCH_API_KEY` | A query key. The API only reads the index |
| `AZURE_SEARCH_INDEX` | Name of the knowledge base index |

### Setting it up on Azure

Sign in with the Azure CLI (`az login`), then run `python scripts/deploy_ai.py`. The script:

- creates an Azure OpenAI resource with a chat deployment and an embedding deployment, choosing the first small chat model the subscription has quota for
- creates an Azure AI Search service on the free tier
- creates the search index and loads every article from `knowledge-base/`
- runs one search and one triage as a test, and stops if either fails
- sets the environment variables above on the web app

It shows what it will do and waits for "yes" before changing anything. Run it again after adding or changing an article.

## Microsoft 365 and Power Platform

Step 3 connects the ticket API to Microsoft 365. Two files in this repo make it possible:

| File | What it is for | Rebuilt by |
|---|---|---|
| `microsoft-365/helpdesk-connector.swagger.json` | The custom connector definition that lets Power Automate and Power Apps call the ticket API with the API key. Power Platform custom connectors only accept OpenAPI 2.0, so the file is converted from the API's own OpenAPI 3.1 document | `python scripts/build_connector.py` |
| `microsoft-365/it-knowledge-base.csv` | The knowledge base as one row per article, for creating a SharePoint list with New list > From CSV | `python scripts/export_kb_csv.py` |

What was built in Microsoft 365 from those files:

| Part | What it does |
|---|---|
| SharePoint list `it-knowledge-base` | The knowledge base articles, created from the CSV file, on the IT Helpdesk team site |
| Custom connector `Upward Forge Helpdesk` | Created from the swagger file. Power Automate and Power Apps call the ticket API through it with the API key |
| Power Automate flow `Raise and triage ticket` | Called from Power Apps with a title, description, requester name and requester email. It raises the ticket, asks the API to triage it with AI, and if the priority is `URGENT` it posts a message to the Urgent tickets channel in the IT Helpdesk team in Microsoft Teams. It then returns the ticket number, category, priority and suggested fix |
| Power Apps canvas app `Upward Forge IT Helpdesk` | A form with four boxes and a Raise ticket button. It runs the flow and shows the ticket number, category, priority and suggested fix |

The flow and the app live in the Microsoft 365 tenant, so they are not stored in this repo. The connector file is what rebuilds the link to the API.

## PyTorch model, MCP server and AKS

Step 4 adds three separate pieces.

### PyTorch ticket-category model (`ml/`)

A small PyTorch classifier that predicts a ticket's category from its title and description. The API's AI triage uses Azure OpenAI; this is the comparison: it runs locally in milliseconds, costs nothing per ticket and needs no network, but it only knows seven categories and writes no fix. There are no real tickets for this project, so it is trained on synthetic ones: 89% accuracy on wordings it never saw in training and 79% on 56 hand-written tickets. See `ml/README.md` for how it works, the numbers and the mistakes it makes.

### MCP server (`mcp-server/`)

An MCP server with five tools (create, search, get and resolve ticket, and search the knowledge base) that calls the live API, so an AI assistant such as Claude can work the helpdesk. The API key comes from the `HELPDESK_API_KEY` environment variable and is never printed. See `mcp-server/README.md` for the Claude Desktop setup.

### AKS (`k8s/`, `scripts/deploy_aks.py`, `ticket-api/Dockerfile`)

The same API in a container on Kubernetes.

1. The `Build image` GitHub Action builds `ticket-api/Dockerfile` and pushes `ghcr.io/pjekpo/ai-it-helpdesk-api` on every push to `main` that changes the API. After the first run, set the package to public (GitHub profile > Packages > `ai-it-helpdesk-api` > Package settings > Change visibility), because the cluster pulls it without signing in.
2. `python scripts/deploy_aks.py up` shows what it will create, waits for "yes", creates a one-node Free tier cluster, deploys the API behind a load balancer and tests it. It needs only the Azure CLI, because kubectl runs through `az aks command invoke`.
3. `python scripts/deploy_aks.py down` deletes the whole resource group, again after "yes".

The cluster costs money while it exists, so it is created for the demo and deleted straight after. The Azure Container Registry is not used: Azure blocks image builds there on free trial subscriptions, and GitHub's registry costs nothing. The cluster runs on the in-memory H2 database, so tickets are lost when the pod restarts. It shows the deployment, not a second production system. The demo API key is random, saved in `scripts/aks-demo-key.txt` (git-ignored) and never printed.

`demo/helpdesk-aks-demo.mp4` is a two-minute recording of that demo: the image build on GitHub, `deploy_aks.py up` passing its five checks, a ticket created and read back through Swagger on the cluster's public address, and the cluster in the Azure portal. Account details and the demo API key are blurred.

## Pipeline

`azure-pipelines.yml` has three stages:

1. **Test**: runs `mvn verify`, then publishes the JUnit results and the coverage report.
2. **Build**: packages `ticket-api.jar` and publishes it as a pipeline artifact.
3. **Deploy**: deploys the jar to Azure App Service (Linux, Java 21). Runs for `main` only.

### One-time setup

1. Create an Azure DevOps organisation and project.
2. Open Organization settings > Billing, select "Set up billing" and link your Azure subscription. The free Microsoft-hosted parallel job (1,800 minutes a month for private projects) is then granted automatically. Check it under Organization settings > Pipelines > Parallel jobs.
3. In Pipelines, create a new pipeline, choose this repo, then choose "Existing Azure Pipelines YAML file" and select `/azure-pipelines.yml`.

### Switching on the Deploy stage

1. Sign in with the Azure CLI (`az login`), then run `python scripts/deploy_azure.py`. The script:
   - reuses a Linux App Service plan and SQL server if the subscription already has them, and creates free-tier ones if not
   - creates the web app (Java 21) and a `helpdesk` database on the Azure SQL free offer
   - sets the environment variables from "Configuration for Azure" on the web app, with a generated API key
   - sets `webAppName` and `deploy: true` in `azure-pipelines.yml`

   It shows what it will do and waits for "yes" before changing anything. It is safe to run again.
2. In Azure DevOps, create an environment named `helpdesk-production` (Pipelines > Environments, Resource: None).
3. In Azure DevOps, create an Azure Resource Manager service connection named `helpdesk-azure` (Project settings > Service connections), scoped to the resource group the script prints. If the automatic option fails, choose the manual option and run `python scripts/service_connection.py`, which creates the Azure identity for it.
4. Commit and push. The pipeline then tests, builds and deploys.
