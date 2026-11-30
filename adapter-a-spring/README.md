# Adapter A · Task coordinator

Adapter A is the Java 21 and Spring Boot entry point for PS-021. It saves tasks in PostgreSQL, dispatches orders to Adapter B, and records the result and attempt history. During recovery it reuses the original task, dialog, and request IDs.

For the full Docker demo, see the [project README](../README.md) and [CLI guide](../cli/README.md).

## Run locally

Start PostgreSQL and [Adapter B](../adapter-b-fastapi/README.md). Open this folder in IntelliJ as a Maven project, select JDK 21, and run `AdapterASpringApplication`. Set `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` in your local run configuration. Flyway manages the `adapter_a` schema.

For the Standard run, launch from this folder with the Maven wrapper:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.port=8080 --planner.mode=passthrough --transport=rest --b.base-url=http://127.0.0.1:8000"
```

On Linux or macOS, use `sh ./mvnw` in place of `.\mvnw.cmd`. Check `http://localhost:8080/status` for the active planner and transport. Enable fault injection on both adapters for manual fault tests.

## Modes and endpoints

- **Standard** sends structured orders over REST using the passthrough planner.
- **AI** extracts order fields with Gemini. **Agentic** asks Gemini to propose a tool and validates its arguments. Both modes use MCP to call B. Managed CLI mode applies the matching Compose settings.

| Endpoint | Purpose |
| --- | --- |
| `GET /status` | Read runtime settings. |
| `POST /tasks` | Create a task. |
| `GET /tasks/{taskId}` | Read task state and result. |
| `GET /tasks/{taskId}/events` | Read attempt history. |
| `POST /dialogs/{dialogId}/ask` | Ask about an existing dialog. |

In the lost-response demo, the attempt history shows the simulated HTTP 503 followed by a successful retry. Use the dialog ID to check that B recorded one effect.
