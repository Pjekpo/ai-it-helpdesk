# Writes the knowledge base articles as a CSV file that a SharePoint list can be created from. Run: python scripts/export_kb_csv.py
#
# In SharePoint or Microsoft Lists: New list > From CSV > upload microsoft-365/it-knowledge-base.csv.
# Run it again after adding or changing an article in knowledge-base/.

import csv
import re
import sys
from pathlib import Path

# ----------------------------------------------------------------- settings
OUTPUT_FILE = "microsoft-365/it-knowledge-base.csv"
# List column name -> the heading of the article section that fills it.
SECTIONS = {
    "Symptoms": "Symptoms",
    "FirstLineSteps": "First-line steps (L1)",
    "AdminSteps": "Admin steps (L2)",
    "EscalateWhen": "Escalate when",
}
# ---------------------------------------------------------------------------

REPO_ROOT = Path(__file__).resolve().parent.parent
KB_FOLDER = REPO_ROOT / "knowledge-base"
COLUMNS = ["Title", "ArticleId", "Category", "UsualPriority", "Keywords"] + list(SECTIONS)
SHORT_COLUMNS = COLUMNS[:5]   # these become "Single line of text" columns, which hold 255 characters
SHORT_LIMIT = 255
PRIORITIES = ["LOW", "MEDIUM", "HIGH", "URGENT"]   # TicketPriority.java


def stop(message):
    print()
    print("STOPPED: " + message)
    sys.exit(1)


def one_line(markdown):
    """
    Turns a section into plain text on one line. Every cell is kept on one line because a line
    break inside a cell is the usual reason a CSV import puts data in the wrong column.
    """
    lines = []
    for line in markdown.splitlines():
        line = line.strip().replace("`", "")
        if line.startswith("- "):
            line = line[2:]
        if line:
            lines.append(line)
    return re.sub(r"\s+", " ", " ".join(lines))


def read_article(path):
    text = path.read_text(encoding="utf-8").replace("\r\n", "\n")
    match = re.match(r"---\n(.*?)\n---\n(.*)", text, re.S)
    if not match:
        stop(path.name + " does not start with the id, title, category and keywords block.")
    details = {}
    for line in match.group(1).splitlines():
        if ":" in line:
            name, value = line.split(":", 1)
            details[name.strip()] = value.strip()

    # Split the body at each "## Heading" line.
    parts = re.split(r"(?m)^## (.+)$", match.group(2))
    sections = {parts[i].strip(): parts[i + 1] for i in range(1, len(parts) - 1, 2)}
    row = {"Title": details.get("title", ""), "ArticleId": details.get("id", ""),
           "Category": details.get("category", ""), "Keywords": details.get("keywords", "")}
    for column, heading in SECTIONS.items():
        if heading not in sections or not sections[heading].strip():
            stop(path.name + ' has no "## ' + heading + '" section.')
        row[column] = one_line(sections[heading])
    priority = re.search(r"Usual priority: ([A-Z]+)", sections[SECTIONS["Symptoms"]])
    if not priority or priority.group(1) not in PRIORITIES:
        stop(path.name + ' does not say "Usual priority:" followed by one of ' + ", ".join(PRIORITIES) + ".")
    row["UsualPriority"] = priority.group(1)

    for column in SHORT_COLUMNS:
        if not row[column]:
            stop(path.name + ": " + column + " is empty.")
        if len(row[column]) > SHORT_LIMIT:
            stop(path.name + ": " + column + " is longer than " + str(SHORT_LIMIT) + " characters.")
    return row


def main():
    paths = [p for p in sorted(KB_FOLDER.glob("*.md")) if p.name.lower() != "readme.md"]
    if not paths:
        stop("No articles were found in " + str(KB_FOLDER) + ".")
    rows = [read_article(path) for path in paths]

    output = REPO_ROOT / OUTPUT_FILE
    output.parent.mkdir(parents=True, exist_ok=True)
    with open(output, "w", encoding="utf-8", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=COLUMNS, quoting=csv.QUOTE_ALL, lineterminator="\r\n")
        writer.writeheader()
        writer.writerows(rows)

    print(OUTPUT_FILE + " written: " + str(len(rows)) + " articles, " + str(len(COLUMNS)) + " columns.")
    print("Columns: " + ", ".join(COLUMNS))
    for category in sorted({row["Category"] for row in rows}):
        print("  " + category.ljust(16) + str(sum(1 for row in rows if row["Category"] == category)))


if __name__ == "__main__":
    main()
