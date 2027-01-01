"""Finds links in the repository's Markdown files that lead nowhere: to a file that git does not have, or to a heading
that is not there. Links to other sites are left alone. Run by `make docs-check`, from the root of the repository.
"""

import re
import subprocess
import sys
from pathlib import Path, PurePosixPath
from posixpath import normpath
from urllib.parse import unquote

LINK = re.compile(r"\[(?:[^\[\]]|\[[^\]]*\])*\]\(\s*<?([^)\s>]+)>?(?:\s+\"[^\"]*\")?\s*\)")
REFERENCE = re.compile(r"^ {0,3}\[[^\]]+\]:\s*<?(\S+?)>?(?:\s|$)")
HEADING = re.compile(r"^ {0,3}#{1,6}\s+(.*?)\s*#*\s*$")
ANCHOR = re.compile(r"<[^>]+\s(?:id|name)=\"([^\"]+)\"")
FENCE = re.compile(r"^\s*(`{3,}|~{3,})")
CODE = re.compile(r"(`+)(?!`).*?(?<!`)\1(?!`)")
SITE = re.compile(r"^(?:[a-z][a-z0-9+.-]*:|//)", re.IGNORECASE)


def prose(text):
    """The numbered lines that are not in a code block."""
    fence = None
    for number, line in enumerate(text.splitlines(), 1):
        mark = FENCE.match(line)
        if fence:
            if mark and mark[1].startswith(fence) and not line.strip(" \t`~"):
                fence = None
        elif mark:
            fence = mark[1]
        else:
            yield number, line


def anchors(text):
    """What GitHub calls the headings: lower case, no punctuation, hyphens for spaces, a number when one comes again."""
    found = set()
    for _, line in prose(text):
        found.update(ANCHOR.findall(line))
        heading = HEADING.match(line)
        if heading:
            title = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", heading[1])
            name = re.sub(r"[^\w\- ]", "", title.lower()).replace(" ", "-")
            again, unique = 0, name
            while unique in found:
                again += 1
                unique = f"{name}-{again}"
            found.add(unique)
    return found


def main():
    listed = subprocess.run(
        ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard"], check=True, capture_output=True
    ).stdout.decode()
    files = {name for name in listed.split("\0") if name and Path(name).exists()}
    folders = {str(parent) for name in files for parent in PurePosixPath(name).parents}
    texts = {name: Path(name).read_text(encoding="utf-8") for name in files if name.endswith(".md")}
    headings = {}
    broken = checked = 0
    for name in sorted(texts):
        for number, line in prose(texts[name]):
            line = CODE.sub("", line)
            for link in LINK.findall(line) + REFERENCE.findall(line):
                if SITE.match(link):
                    continue
                checked += 1
                path, _, heading = unquote(link).partition("#")
                target = normpath(PurePosixPath(name).parent / path) if path else name
                problem = None
                if target not in files and target not in folders:
                    problem = "no such file"
                elif heading and target in texts:
                    if target not in headings:
                        headings[target] = anchors(texts[target])
                    if heading not in headings[target]:
                        problem = "no such heading"
                if problem:
                    broken += 1
                    print(f"{name}:{number}: {link}: {problem}")
    print(f"{checked} links in {len(texts)} files, {broken} broken")
    return 1 if broken else 0


if __name__ == "__main__":
    sys.exit(main())
