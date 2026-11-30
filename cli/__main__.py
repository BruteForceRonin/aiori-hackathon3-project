"""Interactive client for Adapter A's task API."""

import argparse
import json
import os
from pathlib import Path
from shutil import get_terminal_size
import subprocess
import sys
from textwrap import wrap
import time
from typing import Any
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import Request, urlopen
from uuid import UUID, uuid4


MODES = {"1": "Standard", "2": "AI", "3": "Agentic", "4": "Fault testing"}
ACTIVE = {"CREATED", "IN_PROGRESS", "INTERRUPTED"}
TERMINAL = {"COMPLETED", "FAILED"}
SCENARIOS = {
    "1": ("B unavailable before dispatch", None),
    "2": ("B crashes while processing", "crash-during"),
    "3": ("B completes but its response is lost", "drop-response"),
    "4": ("B restarts after completion", None),
    "5": ("A restarts mid-task", "delay=20000"),
    "6": ("Retry during B processing (S5 overlap)", "delay=20000"),
}
IDENTITY_FIELDS = ("task_id", "dialog_id", "request_id")
B_PROCESSING_MESSAGE = "Request is already being processed."
COLOR = sys.stdout.isatty() and "NO_COLOR" not in os.environ
PROJECT_TITLE = "PS-021 — Recovering Tasks Across Agent Adapters Without Duplicate Side Effects"


def paint(value: str, color: str) -> str:
    return f"\033[{color}m{value}\033[0m" if COLOR else value


def step(number: int, label: str) -> None:
    print(f"\n{paint(f'[{number}/4] {label}', '1;38;5;209')}")


def heading(label: str) -> None:
    print(paint(label, "1;36"))


def show_welcome() -> None:
    width = max(16, min(88, get_terminal_size(fallback=(88, 24)).columns))
    content_width = width - 6
    sections = [
        (PROJECT_TITLE, "1;38;5;215"),
        ("Problem  ·  A restart or disconnect can lose task context. Retrying may repeat an operation.", "0"),
        ("Aim  ·  Use shared dialog IDs and durable state to recover the same task and prevent duplicate effects across five disconnect and retry scenarios.", "0"),
    ]
    try:
        "╭─╮│╰╯—·".encode(sys.stdout.encoding or "utf-8")
    except UnicodeEncodeError:
        for paragraph, style in sections:
            print(paint("\n".join(wrap(paragraph.replace("—", "-").replace("·", "-"), width)), style))
        print()
        return

    border = "38;5;173"
    print(paint("╭" + "─" * (width - 2) + "╮", border))
    for index, (paragraph, style) in enumerate(sections):
        for line in ([""] if index else []) + wrap(paragraph, content_width):
            print(f"{paint('│', border)}  {paint(line.ljust(content_width), style)}  {paint('│', border)}")
    print(paint("╰" + "─" * (width - 2) + "╯", border))
    print()


class ApiError(Exception):
    """An HTTP, connection, or response error from an adapter."""


class AdapterConnectionRefused(ApiError):
    """The connection failed before the request could be sent."""


def request_json(url: str, body: dict[str, Any] | None = None,
                 *, timeout: float = 30, fault: str | None = None) -> Any:
    data = json.dumps(body).encode() if body is not None else None
    request = Request(url, data=data, headers={
        "Accept": "application/json",
        "Content-Type": "application/json",
    })
    if fault:
        request.add_header("X-Fault", fault)
    try:
        with urlopen(request, timeout=timeout) as response:
            return json.load(response)
    except HTTPError as error:
        with error:
            detail = error.read().decode(errors="replace").strip()
        try:
            fields = json.loads(detail)
            if isinstance(fields, dict):
                message = fields.get("detail", fields.get("message"))
                if isinstance(message, dict):
                    message = message.get("message")
                detail = message if isinstance(message, str) else str(error.reason)
            else:
                detail = str(error.reason)
        except ValueError:
            detail = str(error.reason)
        raise ApiError(f"HTTP {error.code}: {detail}") from error
    except URLError as error:
        if isinstance(error.reason, ConnectionRefusedError):
            raise AdapterConnectionRefused(f"Connection refused at {url}.") from error
        raise ApiError(f"Connection failed: {error}") from error
    except ConnectionRefusedError as error:
        raise AdapterConnectionRefused(f"Connection refused at {url}.") from error
    except TimeoutError as error:
        raise ApiError(f"Connection failed: {error}") from error
    except (ValueError, OSError) as error:
        raise ApiError(f"Could not read adapter response: {error}") from error


def request_task(url: str, body: dict[str, Any] | None = None,
                 *, timeout: float = 30, fault: str | None = None,
                 response_field: str = "state") -> dict[str, Any]:
    result = request_json(url, body, timeout=timeout, fault=fault)
    adapter = "B" if response_field == "status" else "A"
    if not isinstance(result, dict):
        raise ApiError(f"Expected a JSON object from Adapter {adapter}.")
    for field in IDENTITY_FIELDS:
        value = result.get(field)
        try:
            if not isinstance(value, str):
                raise ValueError
            UUID(value)
        except ValueError as error:
            raise ApiError(f"Adapter {adapter} returned a missing or invalid {field}.") from error
    state = result.get(response_field)
    supported = TERMINAL | {"IN_PROGRESS"} if response_field == "status" else ACTIVE | TERMINAL
    if not isinstance(state, str) or state not in supported:
        raise ApiError(f"Unexpected {response_field} from adapter: {state!r}")
    return result


def prompt_order(mode: str) -> dict[str, Any]:
    if mode in {"AI", "Agentic"}:
        instruction = input("Order instruction: ").strip()
        if not instruction:
            raise ValueError("Enter an order instruction.")
        return {"instruction": instruction}

    item = input("Item: ").strip()
    if not 1 <= len(item.encode("utf-16-le")) // 2 <= 64:
        raise ValueError("Item must be 1–64 characters.")
    try:
        quantity = int(input("Quantity (1–1000): ").strip())
    except ValueError as error:
        raise ValueError("Quantity must be a whole number from 1 to 1000.") from error
    if not 1 <= quantity <= 1000:
        raise ValueError("Quantity must be a whole number from 1 to 1000.")
    return {"payload": {"action": "record_order",
                        "parameters": {"item": item, "quantity": quantity}}}


def show_task(task: dict[str, Any]) -> None:
    state = task.get("state", task.get("status"))
    color = {"COMPLETED": "32", "FAILED": "31", "INTERRUPTED": "33"}.get(state, "36")
    print(paint(str(state), f"1;{color}"))
    for key, label in (
        ("task_id", "Task"), ("dialog_id", "Dialog"), ("request_id", "Request"),
        ("attempt_count", "Attempts"), ("duplicate", "Duplicate"), ("last_error", "Error"),
    ):
        if task.get(key) is not None:
            print(f"  {label:<10} {task[key]}")
    if task.get("agent_answer"):
        print(f"  Answer     {task['agent_answer']}")


def show_worker_result(result: Any) -> None:
    if isinstance(result, dict):
        echo = result.get("echo")
        parameters = echo.get("parameters") if isinstance(echo, dict) else None
        if isinstance(parameters, dict):
            print(f"  Order      {parameters.get('quantity')} x {parameters.get('item')}")
        for key, label in (("worker", "Worker"), ("agent_note", "Worker note"), ("answer", "Answer")):
            if isinstance(result.get(key), str):
                print(f"  {label:<10} {result[key]}")


def watch_task(url: str, task: dict[str, Any], wait_seconds: int,
               *, tolerate_outage: bool = False, show_b_overlap: bool = False) -> dict[str, Any]:
    deadline = time.monotonic() + wait_seconds
    waiting = False
    while task["state"] in ACTIVE:
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            break
        time.sleep(min(1, remaining))
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            break
        try:
            current = request_task(url, timeout=min(10, remaining))
        except ApiError as error:
            if not tolerate_outage or not (
                isinstance(error, AdapterConnectionRefused) or str(error).startswith("Connection failed:")
            ):
                raise
            if not waiting:
                print(paint("Adapter A is unavailable. Waiting for it to restart...", "33"))
            waiting = True
            continue
        waiting = False
        for field in IDENTITY_FIELDS:
            if current[field] != task[field]:
                raise ApiError(f"Adapter A returned a different {field}.")
        if (current["state"], current.get("attempt_count")) != (
            task["state"], task.get("attempt_count")
        ):
            heading(f"Adapter A  {current['state']}  ·  attempt {current.get('attempt_count')}")
            if current.get("last_error"):
                print(f"  {current['last_error']}")
            if (show_b_overlap and current["state"] == "INTERRUPTED"
                    and current.get("attempt_count", 0) > 1
                    and current.get("last_error") == B_PROCESSING_MESSAGE):
                heading("Adapter B  IN_PROGRESS  ·  reported by A on retry")
        task = current
    return task


def show_evidence(task_url: str, scenario: str | None) -> None:
    heading("Adapter A  /  recorded evidence")
    try:
        events = request_json(f"{task_url}/events", timeout=5)
        if not isinstance(events, list) or any(
            not isinstance(event, dict) or type(event.get("attempt")) is not int
            or not isinstance(event.get("event_type"), str)
            or (event.get("message") is not None and not isinstance(event["message"], str))
            for event in events
        ):
            raise ApiError("Invalid task event response.")
    except ApiError as error:
        print(paint(f"  Evidence unavailable: {error}", "33"))
        return

    labels = {
        "transport_error": "Transport interrupted",
        "b_in_progress": "B returned IN_PROGRESS",
        "recovered_after_restart": "A recovered after restart",
        "completed": "A recorded completion",
    }
    for event in events:
        event_type = event["event_type"]
        if event_type in labels:
            detail = f" ({event['message']})" if event.get("message") else ""
            print(f"  Attempt {event['attempt']}  {labels[event_type]}{detail}")

    if scenario == "6" and not any(
        event["event_type"] == "b_in_progress" and event["attempt"] > 1 for event in events
    ):
        print(paint("  Evidence does not show B returning IN_PROGRESS on a retry.", "33"))
    if scenario == "5" and not any(event["event_type"] == "recovered_after_restart" for event in events):
        print(paint("  Restart recovery unverified. A did not record recovered_after_restart.", "33"))
    if scenario == "3":
        dropped = any(event["event_type"] == "transport_error"
                      and event["attempt"] == 1 and event.get("message") == "B returned HTTP 503"
                      for event in events)
        replayed = any(event["event_type"] == "completed" and event["attempt"] > 1
                       and "duplicate=true" in (event.get("message") or "") for event in events)
        if dropped and replayed:
            print(paint("  Response-loss recovery verified.", "32"))
        else:
            print(paint("  Response-loss recovery unverified. Expected HTTP 503 and a duplicate replay.", "33"))


def choose(prompt: str, options: dict[str, str], default: str | None = None) -> str:
    for key, label in options.items():
        print(f"  {paint(key, '36')}  {label}")
    while True:
        value = input(prompt).strip() or default
        if value in options:
            return value
        print("Choose one of the listed numbers.")


def run_b_replay(b_url: str, payload: dict[str, Any]) -> None:
    url = f"{b_url}/v1/requests"
    body = {key: str(uuid4()) for key in IDENTITY_FIELDS}
    body["payload"] = payload
    original = request_task(url, body, response_field="status")
    if original["status"] != "COMPLETED":
        raise ApiError(f"B returned {original['status']} for the original order.")
    replay = request_task(url, body, response_field="status")
    if (replay.get("duplicate") is not True or replay["status"] != "COMPLETED"
            or replay["result"] != original["result"]
            or any(replay[key] != body[key] for key in IDENTITY_FIELDS)):
        raise ApiError("B did not replay the same order result.")
    changed = dict(body, payload=dict(payload, parameters=dict(
        payload["parameters"], item="changed item" if payload["parameters"]["item"] != "changed item"
        else "different item")))
    try:
        request_task(url, changed, response_field="status")
    except ApiError as error:
        if not isinstance(error.__cause__, HTTPError) or error.__cause__.code != 409:
            raise
    else:
        raise ApiError("B unexpectedly accepted a changed payload for the same IDs.")
    step(4, "Result")
    heading("Adapter B  /  replay")
    show_task(replay)
    show_worker_result(replay.get("result"))
    print("Changed payload rejected with HTTP 409.")


def compose_command() -> list[str]:
    compose_file = Path(__file__).resolve().parents[1] / "compose.yaml"
    return ["docker", "compose", "--env-file", os.devnull, "-f", str(compose_file)]


def run_compose(*args: str, env: dict[str, str] | None = None) -> None:
    try:
        subprocess.run([*compose_command(), *args], env=env, check=True, timeout=120)
    except FileNotFoundError as error:
        raise ApiError("Docker CLI was not found on PATH.") from error
    except subprocess.CalledProcessError as error:
        raise ApiError(f"Compose command failed (exit {error.returncode}).") from error
    except subprocess.TimeoutExpired as error:
        raise ApiError("Compose timed out. Check container status before retrying.") from error


def apply_demo_mode(mode: str, planner: str, worker: str, scenario: str | None) -> None:
    ai = worker == "llm"
    env = dict(os.environ, A_PLANNER_MODE=planner,
               A_TRANSPORT="mcp" if ai else "rest", B_WORKER_MODE=worker,
               A_CHAT_MODEL="google-genai" if ai else "none",
               A_CHAT_CLIENT_ENABLED="true" if ai else "false",
               DEMO_FAULT_INJECTION="true" if mode == "Fault testing" else "false",
               DEMO_STALE_CLAIM_SECONDS="25",
               A_READ_TIMEOUT_MS="25000" if scenario == "5" else "15000" if ai else "5000")
    if ai:
        shared_key = env.get("GEMINI_API_KEY", "").strip()
        for name in ("A_GEMINI_API_KEY", "B_GEMINI_API_KEY"):
            key = env.get(name, "").strip() or shared_key
            if not key:
                raise ApiError(f"Set {name} in the CLI launch environment before selecting this mode.")
            env[name] = key
    heading(f"Preparing {mode} containers")
    run_compose("up", "-d", "--no-build", "--pull", "never", "--wait",
                "--wait-timeout", "90", env=env)


def wait_for_task_state(url: str, target: str) -> None:
    deadline = time.monotonic() + 12
    while time.monotonic() < deadline:
        task = request_task(url, timeout=2)
        if task["state"] == target:
            return
        if task["state"] in TERMINAL:
            break
        time.sleep(0.2)
    raise ApiError(f"Task did not reach {target} in time.")


def run_demo(base_url: str, b_url: str, wait_seconds: int, mode: str, *, managed: bool = False) -> None:
    tasks_url = f"{base_url}/tasks"
    planner, worker = {
        "Standard": ("passthrough", "stub"),
        "AI": ("llm", "llm"),
        "Agentic": ("agentic", "llm"),
        "Fault testing": ("passthrough", "stub"),
    }[mode]
    step(2, "Choose a run and enter the order")
    options = {"2": "Simulate a failure"} if mode == "Fault testing" else {"1": "Normal run"}
    options["3"] = "Resume a task"
    if mode in {"AI", "Agentic"}:
        options["4"] = "Ask about a dialog"
    options["5"] = "Inspect a dialog in B"
    if mode == "Fault testing":
        options["6"] = "Run a B order and check replay protection"
        options["7"] = "Submit an invalid quantity through A"
    default = next(iter(options))
    action = choose(f"Run [{default}]: ", options, default)
    scenario = None
    fault = None
    body = None
    if action == "2":
        scenario = choose("Scenario: ", {key: value[0] for key, value in SCENARIOS.items()})
        fault = SCENARIOS[scenario][1]
    if managed:
        apply_demo_mode(mode, planner, worker, scenario)
    a_status = request_json(f"{base_url}/status", timeout=5)
    b_status = request_json(f"{b_url}/status", timeout=5)
    transport = a_status.get("transport")
    print(f"Adapter A  {a_status.get('planner_mode')} / {transport}"
          f"    Adapter B  {b_status.get('worker_mode')}")
    allowed = {"rest", "mcp"} if mode == "Standard" else {"rest"} if mode == "Fault testing" else {"mcp"}
    if (a_status.get("planner_mode") != planner or b_status.get("worker_mode") != worker
            or transport not in allowed):
        raise ApiError(f"{mode} requires A planner {planner}, transport {' or '.join(sorted(allowed))},"
                       f" and B worker {worker}.")
    if fault and not (a_status.get("fault_injection") and b_status.get("fault_injection")):
        raise ApiError("Enable fault injection on both adapters for this scenario.")
    while True:
        try:
            if action == "5":
                dialog_id = UUID(input("Dialog ID: ").strip())
            elif action == "4":
                dialog_id = UUID(input("Dialog ID: ").strip())
                question = input("Question: ").strip()
                if not question or len(question) > 300:
                    raise ValueError("Enter a question between 1 and 300 characters.")
            elif action == "3":
                task_url = f"{tasks_url}/{UUID(input('Task ID: ').strip())}"
            else:
                body = prompt_order(mode)
                if action == "7":
                    body["payload"]["parameters"]["quantity"] = 0
            break
        except ValueError as error:
            print(paint(str(error), "33"))

    step(3, "Run and watch")
    if action == "5":
        result = request_json(f"{b_url}/v1/dialogs/{dialog_id}/facts")
        step(4, "Result")
        heading(result["status"])
        for key, value in (result.get("facts") or {}).items():
            print(f"{key.replace('_', ' ').capitalize():<16} {value}")
        return
    if action == "7":
        try:
            request_task(tasks_url, body)
        except ApiError as error:
            if not isinstance(error.__cause__, HTTPError) or error.__cause__.code not in (400, 422):
                raise
            step(4, "Result")
            print(f"Adapter A returned {error}")
        else:
            raise ApiError("Adapter A unexpectedly accepted quantity zero.")
        return
    if action == "6":
        run_b_replay(b_url, body["payload"])
        return
    if action == "4":
        answer = request_json(f"{base_url}/dialogs/{dialog_id}/ask", {"question": question})
        step(4, "Result")
        heading(str(answer["status"]))
        if answer.get("answer"):
            print(answer["answer"])
        if answer.get("message"):
            print(f"{answer.get('code')}: {answer['message']}")
        if answer.get("facts"):
            print(f"Effects    {answer['facts']['effect_count']}")
        return
    if scenario == "1" and not managed:
        input("Stop B now, then press Enter to submit through A. ")
    if scenario == "2" and not managed:
        print("B will exit during processing. Restart it as soon as it stops.")
    if scenario == "5" and not managed:
        print("When B receives the delayed request, terminate A while the task is in progress.")
        print("Restart A with the same database and settings. This CLI keeps polling the saved task ID.")
    if scenario == "6":
        print("Leave both adapters running. A should time out and retry while B is still processing.")
        print("Use A's 5s read timeout and 3s retry backoff, and B's stale-claim window above 20s.")
    if managed and scenario == "1":
        run_compose("stop", "adapter-b")
        try:
            task = request_task(tasks_url, body)
            task_url = f"{tasks_url}/{task['task_id']}"
            heading(f"Adapter A  {task['state']}  ·  {task['task_id']}")
            wait_for_task_state(task_url, "INTERRUPTED")
        finally:
            run_compose("start", "adapter-b")
    elif body is not None:
        try:
            task = request_task(tasks_url, body, fault=fault)
        except AdapterConnectionRefused:
            print(f"Start Adapter A at {base_url} or correct --a-url, then retry.")
            raise
        except ApiError:
            print("If submission reached A, it may have created a task. Check before resubmitting.")
            raise
        task_url = f"{tasks_url}/{task['task_id']}"
    else:
        task = request_task(task_url)
    heading(f"Adapter A  {task['state']}  ·  {task['task_id']}")
    if scenario == "1" and not managed:
        print("Watch for INTERRUPTED, then restart B while A still has retries left.")
    if managed and scenario in {"2", "5"}:
        if scenario == "2":
            try:
                wait_for_task_state(task_url, "INTERRUPTED")
            finally:
                run_compose("start", "adapter-b")
        else:
            wait_for_task_state(task_url, "IN_PROGRESS")
            run_compose("kill", "adapter-a")
            run_compose("start", "adapter-a")
    task = watch_task(task_url, task, wait_seconds, tolerate_outage=scenario == "5",
                      show_b_overlap=scenario == "6")
    replay = None
    if scenario == "4" and task["state"] == "COMPLETED" and body is not None:
        if managed:
            run_compose("restart", "adapter-b")
            run_compose("start", "--wait", "--wait-timeout", "30", "adapter-b")
        else:
            input("Restart B with the same database, then press Enter to replay the original request. ")
        replay_body = {key: task[key] for key in IDENTITY_FIELDS}
        replay_body["payload"] = body["payload"]
        replay = request_task(f"{b_url}/v1/requests", replay_body, response_field="status")

    step(4, "Result")
    heading("Adapter A  /  task")
    show_task(task)
    if scenario or action == "3":
        show_evidence(task_url, scenario)
    if replay is not None:
        heading("Adapter B  /  replay")
        show_task(replay)
        show_worker_result(replay.get("result"))
        replay_matches = all(replay.get(key) == task.get(key)
                             for key in IDENTITY_FIELDS)
        if (replay["status"] == "COMPLETED" and replay.get("duplicate") is True
                and replay_matches and isinstance(task.get("result"), dict)
                and replay.get("result") == task["result"]):
            print(paint("B replayed the original result for the same IDs.", "32"))
        else:
            print(paint("Replay verification failed. Check the status, IDs, duplicate flag and result.", "33"))
    if task["state"] in ACTIVE:
        print(f"Watch ended after {wait_seconds}s. Use Resume a task with the ID above.")
    if task["state"] == "COMPLETED":
        heading("Adapter B  /  worker result")
        show_worker_result(task.get("result"))
        try:
            result = request_json(f"{b_url}/v1/dialogs/{task['dialog_id']}/facts", timeout=5)
            if result.get("facts"):
                print(f"  Status     {result['status']}")
                print(f"  Effects    {result['facts']['effect_count']}")
        except ApiError as error:
            print(f"B audit unavailable: {error}")


def base_url(value: str) -> str:
    try:
        url = urlsplit(value)
        port = url.port
    except ValueError as error:
        raise argparse.ArgumentTypeError(str(error)) from error
    if (url.scheme not in {"http", "https"} or not url.hostname or port == 0
            or url.username is not None or url.query or url.fragment):
        raise argparse.ArgumentTypeError("expected an HTTP(S) base URL without credentials, query, or fragment")
    return value.rstrip("/")


def manage_containers() -> None:
    actions = {"1": "Status", "2": "Stop", "3": "Start", "4": "Restart", "5": "Exit"}
    services = {"1": "adapter-a", "2": "adapter-b"}
    heading("PS-021  /  Compose container controls")
    while True:
        action = choose("Action [1]: ", actions, "1")
        if action == "5":
            return
        if action == "1":
            command = ["ps", "--all", *services.values()]
        else:
            service = services[choose("Adapter: ", services)]
            command = [actions[action].lower(), service]
        try:
            run_compose(*command)
        except ApiError as error:
            print(paint(str(error), "31"))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--a-url", type=base_url, default="http://localhost:8080", help="Adapter A base URL")
    parser.add_argument("--b-url", type=base_url, default="http://localhost:8000", help="Adapter B base URL")
    parser.add_argument("--wait-seconds", type=int, default=90, help="Maximum time to watch a task")
    launch = parser.add_mutually_exclusive_group()
    launch.add_argument("--containers", action="store_true", help="Manage the adapter containers")
    launch.add_argument("--managed", action="store_true", help="Apply demo modes and manage restarts with Compose")
    args = parser.parse_args()
    if args.wait_seconds < 1:
        parser.error("--wait-seconds must be positive")
    try:
        if args.containers:
            manage_containers()
        else:
            if args.managed and (args.a_url, args.b_url) != ("http://localhost:8080", "http://localhost:8000"):
                parser.error("--managed requires the default local Compose adapter URLs")
            show_welcome()
            print(f"Adapter A  {args.a_url}    Adapter B  {args.b_url}")
            while True:
                step(1, "Select mode")
                selection = choose("Mode [1]: ", {**MODES, "0": "Exit"}, "1")
                if selection == "0":
                    break
                try:
                    run_demo(args.a_url, args.b_url, args.wait_seconds, MODES[selection], managed=args.managed)
                except ApiError as error:
                    print(paint(f"Error: {error}", "31"), file=sys.stderr)
    except ApiError as error:
        print(paint(f"Error: {error}", "31"), file=sys.stderr)
        raise SystemExit(1) from None
    except (KeyboardInterrupt, EOFError):
        print("\nExiting.")


if __name__ == "__main__":
    main()
