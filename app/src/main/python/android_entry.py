"""Chaquopy entry point for the Android port of tg-ws-proxy.

The Kotlin layer owns the Android lifecycle (foreground service, notification,
UI) and calls the functions below. The proxy itself is the unmodified upstream
``proxy`` package; this module only configures it, runs it on a dedicated
asyncio thread, and exposes a tiny status/log API.
"""
from __future__ import annotations

import asyncio
import logging
import threading
import traceback
from collections import deque

_LOGS: "deque[str]" = deque(maxlen=400)
_LOGS_LOCK = threading.Lock()

_thread = None
_loop = None
_stop_event = None
_stop_requested = False
_error = ""
_started = False
_lock = threading.Lock()
_logging_ready = False

log = logging.getLogger("tg-mtproto-proxy")


class _BufferHandler(logging.Handler):
    def emit(self, record):
        try:
            msg = self.format(record)
        except Exception:
            try:
                msg = record.getMessage()
            except Exception:
                msg = "<unformattable log record>"
        with _LOGS_LOCK:
            _LOGS.append(msg)


def _setup_logging():
    global _logging_ready
    if _logging_ready:
        return
    _logging_ready = True
    root = logging.getLogger()
    root.setLevel(logging.INFO)
    fmt = logging.Formatter("%(asctime)s  %(levelname)-5s  %(message)s",
                            datefmt="%H:%M:%S")
    handler = _BufferHandler()
    handler.setFormatter(fmt)
    root.addHandler(handler)
    for name in ("asyncio", "httpx", "httpcore", "h2", "hpack"):
        logging.getLogger(name).setLevel(logging.WARNING)


def configure(secret_hex, port):
    """Apply settings. Must be called while the proxy is stopped."""
    global _error
    _setup_logging()
    try:
        from proxy.config import proxy_config

        secret = str(secret_hex).strip().lower()
        if len(secret) != 32:
            raise ValueError("secret must be exactly 32 hex characters")
        bytes.fromhex(secret)

        port = int(port)
        if not (1 <= port <= 65535):
            raise ValueError("port out of range")

        proxy_config.secret = secret
        proxy_config.port = port
        proxy_config.host = "127.0.0.1"
        proxy_config.fake_tls_domain = ""
        _error = ""
        return True
    except Exception:
        _error = traceback.format_exc()
        log.error("configure failed:\n%s", _error)
        return False


def start():
    """Start the proxy asynchronously on its own thread."""
    global _thread, _started, _error, _stop_requested
    _setup_logging()
    with _lock:
        if _thread is not None and _thread.is_alive():
            return True
        _error = ""
        _stop_requested = False
        _started = True
        _thread = threading.Thread(
            target=_thread_main, name="tg-ws-proxy", daemon=True)
        _thread.start()
    return True


def stop():
    """Signal the proxy to stop and wait briefly for the thread to finish."""
    global _stop_requested
    _stop_requested = True
    loop = _loop
    event = _stop_event
    if loop is not None and event is not None:
        try:
            loop.call_soon_threadsafe(event.set)
        except RuntimeError:
            pass
    thread = _thread
    if thread is not None and thread.is_alive() and thread is not threading.current_thread():
        thread.join(timeout=4.0)
    return not (thread is not None and thread.is_alive())


def is_running():
    return bool(_thread is not None and _thread.is_alive())


def is_listening():
    try:
        from proxy import tg_ws_proxy as twp
        return bool(is_running() and twp._server_instance is not None)
    except Exception:
        return False


def get_error():
    return _error or ""


def get_link():
    try:
        from proxy.config import proxy_config
        from proxy.utils import get_link_host

        host = get_link_host(proxy_config.host)
        return (f"tg://proxy?server={host}&port={proxy_config.port}"
                f"&secret=dd{proxy_config.secret}")
    except Exception:
        return ""


def get_logs():
    with _LOGS_LOCK:
        return "\n".join(_LOGS)


def _thread_main():
    global _loop, _stop_event, _error, _started
    try:
        asyncio.run(_amain())
    except BaseException:
        _error = traceback.format_exc()
        log.error("proxy thread crashed:\n%s", _error)
    finally:
        _loop = None
        _stop_event = None
        _started = False


async def _amain():
    global _loop, _stop_event
    from proxy import tg_ws_proxy as twp

    _loop = asyncio.get_running_loop()
    _stop_event = asyncio.Event()
    if _stop_requested:
        _stop_event.set()
    await twp._run(_stop_event)
