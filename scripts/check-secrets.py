"""Check the Git index without printing matching lines or credentials."""
from pathlib import PurePosixPath
import re
import subprocess
import sys

patterns = [
    rb"(?:[srp]k_(?:test|live)_|whsec_|gh[pousr]_|github_pat_|AIza)[A-Za-z0-9_-]{16,}",
    rb"(?:AKIA|ASIA)[A-Z0-9]{16}",
    rb"-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----",
    rb"eyJ[\w-]+\.eyJ[\w-]+\.[\w-]{16,}",
]
credential = re.compile(b"|".join(patterns))
setting = re.compile(
    rb"^\s*(?:-\s*)?(?:password|secret|key|access-key|secret-key|JWT_SECRET|"
    rb"SPRING_DATASOURCE_PASSWORD|MYSQL_ROOT_PASSWORD|STRIPE_(?:WEBHOOK_SECRET|SECRET_KEY|API_KEY)|"
    rb"AWS_(?:ACCESS_KEY_ID|SECRET_ACCESS_KEY|SESSION_TOKEN))\s*[:=]\s*(.*)$", re.I
)
failed = False
for row in subprocess.check_output(["git", "ls-files", "--stage", "-z"]).split(b"\0"):
    if not row:
        continue
    meta, raw = row.split(b"\t", 1)
    mode, oid, stage = meta.split()
    if mode == b"160000":
        continue
    path = PurePosixPath(raw.decode(errors="replace"))
    env = path.name == ".env" or path.name.startswith(".env.")
    if (env and path.name != ".env.example") or path.suffix in {".key", ".p12", ".jks"}:
        print(f"Private configuration tracked in {path}")
        failed = True
        continue
    blob = subprocess.check_output(["git", "cat-file", "blob", oid])
    if credential.search(blob):
        print(f"Possible credential in {path}")
        failed = True
    if env or path.name in {"application.yml", "application.yaml", "docker-compose.yml"}:
        for number, line in enumerate(blob.splitlines(), 1):
            match = setting.fullmatch(line)
            if match and match[1] and not re.fullmatch(rb"\$\{[A-Z_]+(?::(?:-|\?[^}]+)?)?\}", match[1]):
                print(f"Use an environment variable in {path} at line {number}")
                failed = True
sys.exit(int(failed))
