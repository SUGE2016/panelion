"""Sum entry assets referenced by index.html, before and after compression."""

import gzip
from pathlib import Path
import re
import sys

for folder in sys.argv[1:]:
    dist = Path(folder)
    links = re.findall(
        r'(?:href|src)="(?:\./)?((?:css|js)/[^"]+\.(?:js|css))"',
        (dist / "index.html").read_text(),
    )
    assert links and len(links) == len(set(links))
    files = [(dist / link).read_bytes() for link in links]
    print(dist.parent.name, dist.name, *links)
    print(
        "entry KiB",
        round(sum(map(len, files)) / 1024, 1),
        "gzip KiB",
        round(sum(len(gzip.compress(data)) for data in files) / 1024, 1),
    )
    all_files = [
        p.read_bytes() for ext in ("js", "css") for p in (dist / ext).glob("*." + ext)
    ]
    print(
        "all JS + CSS KiB (without public runtimes)",
        round(sum(map(len, all_files)) / 1024, 1),
    )
