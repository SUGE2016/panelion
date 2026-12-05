"""Compatibility ASGI entry point for the unified PostgreSQL-backed IdP."""

import sys
from importlib import import_module
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent / "src"))
app = import_module("di_identity.main").app
