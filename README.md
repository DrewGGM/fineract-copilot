# Fineract Copilot

A self-service portal for the borrowers of a microfinance institution whose chat answers from
[Apache Fineract](https://fineract.apache.org), the open source core banking system. A borrower asks "how much do I
owe?", "when is my next installment?" or "simulate a 5,000,000 COP loan over 24 months", and the chat reads the
answer from Fineract through a Spring Boot MCP server.

The chat is [AI Connect](https://github.com/tensorpass/aiconnect)'s `<aiconnect-chat>` Web Component. It runs on each
visitor's own ChatGPT, Claude or Gemini account through AI Wallet, so the server holds no provider key and pays
nothing per answer. The server exposes the borrower's data as MCP tools, and the page calls them.

![The portal with the borrower's loans](docs/portal.png)

![The chat, open on the portal](docs/chat.png)

## Run it

With Docker (the running stack uses about 1.6 GB of memory, most of it Fineract):

```bash
docker compose up --build
```

The first start takes two to three minutes while Fineract creates its database. Then open http://localhost:8080 and
connect your AI in the chat.

Compose starts:

| Service | What it is |
| --- | --- |
| `db` | PostgreSQL 18 with Fineract's two databases |
| `fineract` | The official `apache/fineract:1.16.1` image, reachable only inside the Compose network |
| `seed` | A one-shot Node script (`seed/seed.mjs`) that creates the demo data through Fineract's API: the COP currency, a microcredit product, the borrower with an active loan two installments in, a second borrower, and the portal's own Fineract user |
| `portal` | The Spring Boot app: the Angular page, its REST endpoints and the MCP server at `/api/mcp` |

`docker compose down -v` removes the containers and the data.

### Configuration

| Variable | Default | What it does |
| --- | --- | --- |
| `TENSORPASS_SITE_KEY` | empty | The site's public TensorPass key (`tpk_...`). The page reads it from `/api/config` at run time. Without it the chat answers through AI Wallet or an OpenRouter sign in. |
| `PORTAL_CLIENT_ID` | `1` | The Fineract client the portal serves. The seed's borrower is the first client of a new tenant. |
| `PORTAL_PORT` | `8080` | The port the portal is published on |
| `ALLOWED_ORIGIN` | empty | Sites on another origin that may call the MCP server. Leave it empty: see [Security model](#security-model). |
| `FINERACT_ADMIN_USERNAME`, `FINERACT_ADMIN_PASSWORD` | `mifos`, `password` | Fineract's administrator, which the seed uses. These are the defaults Fineract documents for a local instance. |
| `PORTAL_FINERACT_USERNAME`, `PORTAL_FINERACT_PASSWORD` | `portal`, `Portal-Local-2026` | The restricted Fineract user the seed creates and the portal calls the API as |
| `POSTGRES_USER`, `POSTGRES_PASSWORD` | `postgres`, `postgres` | The database account |

Every credential in `docker-compose.yml` is a local default read from the environment, for a stack that runs on your
machine only.

## Architecture

```mermaid
flowchart LR
    subgraph Browser
        Page["Angular portal"]
        Chat["aiconnect-chat"]
        Wallet["AI Wallet"]
    end
    Provider["Visitor's AI provider"]
    subgraph Compose
        App["Spring Boot app"]
        Fineract["Apache Fineract 1.16.1"]
        DB[("PostgreSQL")]
    end
    Page -- "GET /api/portal" --> App
    Chat -- "MCP over Streamable HTTP, /api/mcp" --> App
    Chat <--> Wallet
    Wallet -- "the visitor's own account" --> Provider
    App -- "REST, as the restricted portal user" --> Fineract
    Fineract --> DB
```

The model never talks to the server. The page lists the tools, the visitor's model asks for a call through the
wallet, and the page runs the call against `/api/mcp` and hands the result back to the model.

The MCP layer follows the AI Connect web components example and is the same as in
[aiconnect-spring-boot-starter](https://github.com/DrewGGM/aiconnect-spring-boot-starter): Spring AI's stateless
Streamable HTTP server, the CORS answers of the example's `cors.mjs`, and the Server Card and AI Catalog of its
`discovery.mjs`, linked from the page with `<link rel="mcp">`.

## Tools

| Tool | What it does | Fineract call | Approval |
| --- | --- | --- | --- |
| `get_my_profile` | The borrower's name, account, office and client since | `GET /clients/{id}` | Read only |
| `list_my_loans` | Each loan with what is owed, what is overdue and the next installment | `GET /clients/{id}/accounts`, `GET /loans/{id}?associations=repaymentSchedule` | Read only |
| `get_loan_schedule` | One loan's installments, paid and pending | `GET /loans/{id}?associations=repaymentSchedule` | Read only |
| `list_loan_products` | Active products with their limits and rate | `GET /loanproducts` | Read only |
| `simulate_loan` | Installments, interest and total of a loan, without saving anything | `POST /loans?command=calculateLoanSchedule` | Read only |
| `submit_loan_application` | Submits an application, which staff then approve or reject in Fineract | `POST /loans` | The borrower approves each call |

Read only tools carry `readOnlyHint: true`, so the chat runs them without a card unless the model says a call changes
data. `submit_loan_application` is not read only, and the page puts it behind an `ask` rule
(`{ tool: 'submit_loan_application', effect: 'ask' }`), so the chat shows Approve or Decline before every call.

Try it with curl:

```bash
curl -s http://localhost:8080/api/mcp \
  -H 'content-type: application/json' -H 'accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"simulate_loan","arguments":{"productId":1,"principal":5000000,"numberOfInstallments":24}}}'
```

## Security model

- **One borrower.** The portal serves the client set in `PORTAL_CLIENT_ID`. No tool takes a client id, and a loan
  of anyone else answers "You have no loan with the id ...", the same as a loan that does not exist. The demo has no
  login, so the client id stands in for the portal's session. In production the session decides the client, and the
  MCP endpoint takes the same session cookie, which is why `ALLOWED_ORIGIN` stays empty: a cross-origin caller
  would otherwise read the borrower's data.
- **Local only.** Without a login, anyone who reaches `/api/mcp` can read the borrower's loans and submit an
  application without the page's approval card, so Compose publishes the portal on `127.0.0.1` only. Do not deploy
  the demo publicly, least of all with a site key: on an https domain the key tells TensorPass where the MCP server
  is, and its connector for Claude and ChatGPT would then reach these tools outside the page.
- **Least privilege in Fineract.** The portal calls Fineract as a user whose role may only read clients, loans and
  loan products and create loan applications. It cannot approve or disburse a loan, record a repayment or read
  anything else. The administrator account is used only by the seed.
- **The approval gate.** The chat asks the borrower before each application, and staff still approve or reject the
  application in Fineract. The approval runs in the page, so the server does not rely on it: every argument is
  checked against the product's limits (amount, decimals, installments, active product) before Fineract sees it.
- **Calls that must run once.** The server stores the call's idempotency key (`_meta` key
  `app.tensorpass/idempotencyKey`) as the loan's external id, which Fineract keeps unique. A copy of the call reads
  back the first application instead of creating a second one, including copies that arrive at the same moment.
  The SDK's `McpToolSource` sends this key on its main branch; the published 0.1.27, which the page pins with its
  hash, does not yet, and the server then treats each call as new, leaving the approval card as the guard. Moving
  the page to the release that sends the key means changing the version and the hash in `web/src/app/app.ts`.
- **Fail closed.** The app does not start without Fineract's address, credentials and the client id. A Fineract
  error or timeout becomes a tool error with Fineract's reason and none of its addresses.
- **No provider key.** The server never calls a model. Answers run on the visitor's own AI account.
- **No free answers.** The page sets `free-answers="false"`, as AI Connect advises for pages that show a customer's
  data, so the borrower's loans never go to TensorPass's free models.
- **Cross-origin calls.** A request whose `Origin` is neither the portal's own nor in `ALLOWED_ORIGIN` gets 403,
  however the path is spelled (`/api/mcp;x=1`, `/api/%6Dcp`).

## Development

The server needs Java 25; the page needs Node.js 24.

```bash
./mvnw verify                      # server tests
cd web && npm ci && npx ng build   # page build
npx ng test --watch=false          # page tests
```

To run the server outside Compose, point it at a Fineract instance that answers over HTTP, or over HTTPS with a
certificate the JVM trusts:

```bash
FINERACT_URL=http://fineract.example:8080/fineract-provider/api/v1 FINERACT_TENANT=default \
FINERACT_USERNAME=portal FINERACT_PASSWORD=... PORTAL_CLIENT_ID=1 ./mvnw spring-boot:run
```

The Docker image builds the Angular page and serves it from the Spring app, so the page and `/api/mcp` share one
origin.

| Path | What it holds |
| --- | --- |
| `src/main/java/.../fineract` | The Fineract REST client and the parts of its resources the portal reads |
| `src/main/java/.../portal` | The tools, the page's endpoints and the portal's settings |
| `src/main/java/.../mcp` | The CORS filter and the discovery documents |
| `web/` | The Angular page with the chat element and its approval rule |
| `seed/seed.mjs` | The demo data |

## Licence

Apache-2.0
