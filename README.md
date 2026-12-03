# PantryPal — Backend

Give it a recipe, get a shopping list. PantryPal turns recipes (a URL, a dish
name, an uploaded file or screenshot, or manually-typed ingredients) into
ingredients, and merges them into
one running shopping list — duplicate ingredients across recipes are
summed instead of piling up as duplicates. There's also a chat endpoint
backed by a local LLM (via [Ollama](https://ollama.com)) so you can manage
the list in plain English: add items, remove them, mark things purchased,
or convert a quantity between units (e.g. "convert the flour from lbs to kg").

Frontend repo: https://github.com/fmalyszczuk/pantrypal-frontend

## Features

- Add recipes by URL (scrapes the page's `schema.org/Recipe` data; URLs are
  SSRF-checked, so internal addresses are refused), by dish
  name ("spaghetti carbonara" — the local LLM suggests a typical ingredient
  list), from an uploaded file (PDF, DOCX, TXT, or a screenshot, photo or
  scanned PDF read by a local vision model), or type ingredients in by hand.
- **Accounts and login**: sign up with an email and password, log in with a session
  cookie (HttpOnly, SameSite, CSRF-protected) stored in PostgreSQL, so logins survive restarts. Every other endpoint is closed to
  anonymous users, and each user only ever sees their own recipes, shopping list and chats.
  Repeated wrong passwords and mass sign-ups are rate limited (429). Sign-up answers the same whether or not the address is taken (the owner is told by email). Set `PANTRYPAL_REQUIRE_HTTPS=true` for any deployment (HTTPS only, Secure cookies, HSTS); see [Authentication and CSRF](#authentication-and-csrf).
- A merged shopping list that sums quantities for repeated ingredients,
  converting between compatible units (200 g + 1 kg = 1200 g) and keeping
  amounts that can't be added (1 pcs onion + 200 g onion) in separate rows.
- **Servings scaling**: cook a recipe for a different number of people and its amounts on the shopping
  list scale to match (see [Servings](#servings)).
- Mark items purchased, edit quantity/unit, or clear the whole list.
- Automatic unit conversion within the same unit family (weight: mg/g/kg/lb,
  volume: ml/l/pint/oz/tsp/tbsp/cup) — count-based units like `pcs` are left
  alone since they can't be converted.
- A `/chat` endpoint that runs a local LLM tool-calling loop against the
  real shopping-list service, so natural-language requests actually change
  the data. It remembers the conversation (send back the `conversationId` it
  returns), so follow-ups like "make it 3 kg" work. It can also add a recipe
  (a dish name or URL), list recipes and delete one. Each response says which
  tools actually ran and whether the list changed, and destructive actions
  (clearing the list, deleting a recipe) need an explicit "yes" first.

## Tech stack

- Java 21, Maven, Spring Boot 4 (Spring Framework 7)
- Spring Web, Validation, Spring Data JPA, PostgreSQL 17 with Flyway migrations
- [Ollama](https://ollama.com) for local, free LLM tool-calling
- Jsoup for recipe page scraping, Apache PDFBox and POI for reading uploaded PDF/DOCX files

## Getting started

Requirements: Java 21, Docker (for the PostgreSQL database), and
[Ollama](https://ollama.com) running locally if you want to use `/chat`.

```powershell
# PostgreSQL (data is kept in a Docker volume) is started by spring-boot:run itself when Docker is running.
# To start it by hand instead: docker compose up -d   (and PANTRYPAL_AUTOSTART_DB=false to turn the automatic start off)

# pull the model once, if you want the chat and from-text/from-file endpoints
ollama pull llama3.2

# only needed to upload images (screenshots/photos) of recipes
ollama pull gemma3:4b

# run the backend
.\mvnw.cmd spring-boot:run
```

The API listens on `http://localhost:8080`. Recipes and the shopping list are stored
in PostgreSQL, so they **survive restarting the app and the database** (`docker compose
down` keeps the data, `docker compose down -v` deletes it). The schema is created by
Flyway migrations in `src/main/resources/db/migration`; to change it, add a new
`V<n>__...sql` file (the next free number, currently `V7`) rather than editing an applied one. The app will not start unless the
database is reachable. Connection settings can be overridden with `PANTRYPAL_DB_URL`,
`PANTRYPAL_DB_USER` and `PANTRYPAL_DB_PASSWORD` (the defaults are for local development
only). To look inside:
`docker exec -it pantrypal-db psql -U pantrypal -d pantrypal`.

Run the tests with:

```powershell
.\mvnw.cmd test
```

The database tests start a throwaway PostgreSQL through Testcontainers, so they need Docker
running (without it they are skipped).

## API overview

**Everything below needs a logged-in user** (anonymous requests get `401`), except the endpoints marked *open*. Requests that change data must also send the CSRF token from the `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header; see [Authentication and CSRF](#authentication-and-csrf) below. The app must be called from the same origin as the frontend (use a dev-server proxy); there is intentionally no CORS.


| Method | Path | What it does |
|---|---|---|
| `POST` | `/auth/register` | Create an account (email + password) — *open* |
| `POST` | `/auth/login` | Log in, sets the session cookie — *open* |
| `GET` | `/auth/csrf` | Get the CSRF token cookie — *open* |
| `GET` | `/auth/me` | Who is logged in (401 if nobody) |
| `POST` | `/auth/verify-email` | Confirm an email address with the emailed token — *open* |
| `POST` | `/auth/resend-verification` | Email the verification link again — *open* |
| `POST` | `/auth/forgot-password` | Email a password reset link — *open* |
| `POST` | `/auth/reset-password` | Set a new password with the emailed token — *open* |
| `POST` | `/auth/logout` | Log out |
| `POST` | `/auth/password` | Change the password (needs the current one); ends the user's other sessions |
| `POST` | `/auth/delete-account` | Delete the account and all its data (needs the password) |
| `GET` | `/shopping-list` | List all shopping-list items |
| `POST` | `/shopping-list/items` | Add an item (sums into an existing one by name) |
| `PATCH` | `/shopping-list/items/{name}` | Update quantity, unit, or purchased status |
| `DELETE` | `/shopping-list/items/{name}` | Remove one item |
| `DELETE` | `/shopping-list` | Clear the whole list |
| `GET` | `/recipes` | List saved recipes |
| `GET` | `/recipes/{id}` | Get one recipe |
| `PATCH` | `/recipes/{id}` | Cook a recipe for a different number of servings (`{ "servings": 8 }`); its shopping-list amounts change to match |
| `DELETE` | `/recipes/{id}` | Delete a recipe (`?removeFromShoppingList=true` also subtracts its ingredients from the list) |
| `POST` | `/recipes` | Add a recipe by typing in its ingredients |
| `POST` | `/recipes/from-url` | Add a recipe by scraping a recipe page |
| `POST` | `/recipes/from-text` | Add a recipe from a dish name (LLM-suggested ingredients) |
| `POST` | `/recipes/from-file` | Add a recipe from an uploaded PDF, DOCX, TXT or image (multipart, field `file`) |
| `POST` | `/chat` | Talk to the shopping list in plain English (optional `conversationId` for memory) |
| `DELETE` | `/chat/{conversationId}` | Forget a conversation |

## Servings

A recipe keeps its ingredient amounts exactly as the source gives them, together with two numbers:

- `baseServings`: how many servings those amounts make. It comes from the page's `recipeYield`, from the
  uploaded document, or from the model (dish names are suggested for 4). It is `null` when nothing says.
- `servings`: how many servings you cook for. It defaults to `baseServings`.

What goes on the shopping list is each amount × `servings / baseServings`. Weights and volumes keep three
decimals; counts (`pcs`, cans, cloves, or no unit) are rounded **up** to a whole number, so 1.5 eggs becomes 2.
Each ingredient in a recipe response has both its own `quantity` and the `shoppingQuantity` that went on the list.

- Every way of adding a recipe takes optional `servings` and `baseServings`: JSON fields for `POST /recipes`,
  `/from-url` and `/from-text`, form fields next to `file` for `/from-file`. `baseServings` overrides what the
  source says, and is how you give it when the source says nothing.
- `PATCH /recipes/{id}` with `{ "servings": 8 }` (and `baseServings` if needed) re-scales a saved recipe. It
  takes the old amounts off the list and puts the new ones on, so other recipes' share of an item is untouched.
  Deleting a recipe with `removeFromShoppingList=true` takes off exactly the scaled amounts it added.
- Asking for `servings` when the recipe's `baseServings` is unknown answers **400** with an explanation; send
  `baseServings` too. Servings must be between 1 and 1000.
- In `/chat`: "add lasagne for 6" or "make the lasagne for 8 instead".

Re-scaling works on the list as it is now: if you have edited or removed an item by hand since, the subtraction
can't take off more than is there (a row at zero is removed).

## Authentication and CSRF

Login is a server-side session. The browser keeps two cookies:

- `PANTRYPAL_SESSION`: the session id. HttpOnly (scripts can't read it), `SameSite=Lax`, 8 h idle timeout.
  Sessions are stored in PostgreSQL, so they survive a restart.
- `XSRF-TOKEN`: the CSRF token. Deliberately readable by scripts, because the frontend has to copy its value
  into an `X-XSRF-TOKEN` header on every `POST`, `PATCH`, `PUT` and `DELETE`, including login and register.

A typical client flow:

1. `GET /auth/csrf` → `204`, sets the `XSRF-TOKEN` cookie.
2. `POST /auth/register` with `{ "email", "password" }` and the `X-XSRF-TOKEN` header → `202`, whether or not
   the address already had an account (the owner finds out by email). Passwords need at least 10 characters,
   at most 72 bytes, and must not be a common password or the email address.
3. Open the link from the verification email. The frontend page behind it posts the token to
   `POST /auth/verify-email` → `204`. Without SMTP configured, emails are only written to the log.
4. `POST /auth/login` → `200` with `{ id, email }` and the session cookie. On login the session id and the
   CSRF token are both replaced, so re-read the `XSRF-TOKEN` cookie before the next request.
5. Use the API. `GET /auth/me` answers `401` when the session is gone, so the frontend knows to show the login page.
6. `POST /auth/logout` → `204`, clears both cookies.

Errors to expect:

| Status | When |
|---|---|
| `401` | Not logged in, or wrong email/password at login (all failures look the same) |
| `403` | Missing or invalid CSRF token; login with an unconfirmed email address; plain HTTP when HTTPS is required |
| `400` | Wrong current password on `/auth/password` or `/auth/delete-account` (never `401`, so the session isn't treated as expired) |
| `429` | Too many login attempts, sign-ups or email requests; wait the number of seconds in `Retry-After` |

The "send me a link" endpoints (`/auth/resend-verification`, `/auth/forgot-password`) answer `204` whatever the
address. Changing or resetting the password ends the user's other sessions and sends a notice email.

There is no CORS: serve the frontend from the same origin, for example through the dev server's proxy. Emailed links
are built from `PANTRYPAL_PUBLIC_URL` (default `http://localhost:5173`).

Settings worth knowing:

| Variable | Default | Effect |
|---|---|---|
| `PANTRYPAL_REQUIRE_HTTPS` | `false` | Refuse plain HTTP, mark cookies Secure, send HSTS. Turn it on for any deployment. |
| `PANTRYPAL_FORWARD_HEADERS` | `none` | Set to `native` behind a trusted reverse proxy that terminates TLS |
| `PANTRYPAL_COOKIE_SECURE` | follows `REQUIRE_HTTPS` | Secure flag on both cookies |
| `PANTRYPAL_REQUIRE_VERIFIED_EMAIL` | `true` | `false` lets unconfirmed accounts log in (development only) |

## Project layout

```
controller/     REST endpoints
service/        Business logic (shopping list, recipes, unit conversion)
repository/     Spring Data JPA repositories
domain/         JPA entities
dto/            Request/response records
exception/      Global exception handler (error responses)
agent/          Ollama tool-calling agent for /chat (tools in agent/tools/)
extraction/     Recipe parsing (URL scraping, dish-name lookup and file reading via Ollama, ingredient line parsing)
auth/           Accounts: sign-up, login, email verification, password reset, throttling, current user
config/         Security (session, CSRF, HTTPS), password hashing and Ollama configuration
mail/           Account emails (verification, reset and notices)
net/            SSRF-safe fetching of user-supplied URLs (SafePageFetcher, UrlGuard)
```

Database migrations live in `src/main/resources/db/migration`.
