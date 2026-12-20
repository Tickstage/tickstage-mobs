import subprocess
import sys
from pathlib import Path

subprocess.run([sys.executable, Path(__file__).resolve().parents[1] / "build.py", "tempest", "--arena", "Tempest-Shrine", *sys.argv[1:]], check=True)
