# copilot-claude

Règles propres au client de l'API Claude, adaptateur sortant de l'assistant de « Mon usine » (D-127, D-131 à D-134, D-138). Les règles générales sont dans le [CLAUDE.md racine](../CLAUDE.md), le port et les cas d'usage dans [copilot-application](../copilot-application/CLAUDE.md).

## Commandes

```bash
./mvnw -q -pl copilot-claude -am test
```

## Rôle et dépendances

- **Role**: `ClaudeLanguageModel implements LanguageModel` (port in `copilot-application`, package `application.assistant`) turns one `ModelRequest` into one streamed call to `POST /v1/messages` and returns the whole `ModelReply`. It does not know the factory report, the tool loop or the prompt: the use case does, in `copilot-application`.
- **Dependencies**: `copilot-application`, Jackson 3 (`jackson-databind`) and `slf4j-api` (the binding is the caller's; `slf4j-simple` is test scope). No Anthropic SDK (it needs Jackson 2, D-127), no Spring, no OkHttp: `java.net.http.HttpClient` only. The enforcer rules `pas-de-spring` and `un-seul-jackson` apply. A tool is translated from its `ToolDefinition` (name, description, `inputSchema` read back as a JSON object); `outputSchema`, `title` and `handler` are never sent.
- **Construction**: `ClaudeLanguageModel(apiKey, baseUrl, connectTimeout, idleTimeout)` (defaults `https://api.anthropic.com`, 10 s, 120 s) and `ClaudeLanguageModel(apiKey)`. The base URL is only changed by tests, for the fake server.

## Protocole

- **Request** (`RequestBody`): headers `x-api-key`, `anthropic-version: 2023-06-01`, `content-type: application/json`, `accept: text/event-stream`. The body has `model`, `max_tokens`, `stream: true`, `thinking: {type: "adaptive"}`, `output_config.effort`, `system` as one text block, `tools`, `tool_choice` and `messages`. A `ToolUse` whose `inputJson` is not a valid JSON object is sent with `input: {}` instead of raising a raw Jackson exception.
  - `cache_control: {type: "ephemeral"}` on the `system` block, on the **last** tool and on the last block of the **last** message (three points, four allowed; a thinking block, which cannot carry it, is skipped).
  - `tool_choice` is `auto`, or `none` when `toolsEnabled` is false: the tools stay declared, so the cache is kept (D-132).
  - **Never** `temperature`, `top_p`, `top_k`, nor `tool_choice` `any` or `tool` (refused by these models with adaptive thinking). Never remove thinking.
  - `ModelBlock.Opaque` is re-injected as the JSON object it holds, untouched: the API checks the signature of a `thinking` block replayed in the same turn.
- **Stream** (`ClaudeLanguageModel.readStream`, `ReplyAssembler`): `event:` / `data:` lines, one block per blank line; comment lines, `ping` and unknown events are ignored (the API adds some).
  - `text_delta` goes to the listener as it arrives, on the caller's thread; a text `content_block_start` calls `textBlockStart()` first, and `thinking_delta`, `signature_delta`, `input_json_delta` and `ping` call `alive()` (the use case's listener turns the first into a paragraph break and the second into an SSE comment; an exception it throws closes the stream). `input_json_delta` is concatenated per block, `{}` when there is none. `thinking_delta` and `signature_delta` rebuild an `Opaque` `{"type":"thinking","thinking":…,"signature":…}`; `redacted_thinking` and any unknown block type are an `Opaque` of their start block (completed by their deltas). An empty text block is dropped (the API refuses it when replayed).
  - Usage: the largest value seen of each counter (`message_start` then `message_delta` are cumulative).
  - `stop_reason`: `end_turn` / `stop_sequence` → `END`, `tool_use` → `TOOL_USE`, `max_tokens` (and `model_context_window_exceeded`) → `MAX_TOKENS`, `refusal` → `REFUSAL`; `pause_turn` and an unknown reason → `END`, with a warning.
  - A stream that ends before `message_stop` or an unreadable event is `UNREACHABLE`.
- **Idle timeout** (`LineSource`): the JDK has no read timeout for a response body, so a virtual thread reads the lines into a queue and the caller waits on it with `idleTimeout`. `HttpRequest.timeout` only bounds the wait for the response headers. A silence closes the stream and fails with `UNREACHABLE`; an interruption closes the stream, restores the interrupt flag and fails with `UNREACHABLE` too. An exception thrown by the listener (the client is gone) closes the stream and goes up as is.

## Erreurs et journaux

- **Errors** (`ApiErrors`), the same table for an HTTP response and for an `error` event in the stream (the status is then 0):

  | API | Kind |
  |-----|------|
  | 401 (`authentication_error`), 403 (`permission_error`) | `KEY_REFUSED` |
  | 402, `billing_error`, or the old 400 « credit balance is too low » | `CREDIT_EXHAUSTED` |
  | 429 with `error.details.error_code` `enforced_spend_limit_reached` | `SPEND_LIMIT` |
  | other 429 (`rate_limit_error`) | `RATE_LIMITED`, with `retry-after` as whole seconds (`null` when absent, a date, unreadable or negative; capped at 3600) |
  | 529, 5xx, `overloaded_error`, `api_error`, `timeout_error` | `OVERLOADED` |
  | 400 and other 4xx | `BAD_REQUEST`, API message in the exception message |
  | I/O error, connect or idle timeout, interruption, broken stream | `UNREACHABLE` |
  | `error` event of an unknown type | `OVERLOADED` |

  A body that is not JSON (a proxy page) counts for its status only. Nothing is retried here (D-134).
- **The key** is only in the `x-api-key` header, built per request. It is never logged, never in an exception message, never in `toString()`. The constructor refuses an empty key or one with a character outside printable ASCII **without quoting it** (the JDK copies an invalid header value into its own message). The logs carry kind, status, API error type and `request-id` (and the API message for a 400), never request headers or body: they hold the player's factory.
- **Tests** (`ClaudeRequestTest`, `ClaudeStreamTest`, `ClaudeErrorTest`, `ClaudeLogTest`): a `com.sun.net.httpserver.HttpServer` on a free loopback port (`FakeAnthropic`) replays SSE streams written by hand in `src/test/resources/sse/` (exact wire form) and records the requests. No test calls the real API, and none needs a key. `ClaudeLogTest` reads what `slf4j-simple` writes on `System.err` to prove the key never appears. To add a case, write the stream in `sse/` rather than building it in code, unless it is a few lines.
