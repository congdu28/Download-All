import sys
from pathlib import Path

# Ensure web/ directory is on sys.path for Vercel Python runtime
WEB_ROOT = Path(__file__).resolve().parent.parent
if str(WEB_ROOT) not in sys.path:
    sys.path.insert(0, str(WEB_ROOT))

from backend.main import app  # noqa: E402, F401
